package io.github.nirtv.home;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Serves the remote's page to the phone, and does what the page asks. Only for the home network. */
final class PhoneServer implements Closeable {
    static final int PORT = 8425;
    private static final int MAX_LINE = 4096;
    private static final int MAX_HEADERS = 60;
    private static final int MAX_BODY = 16384;
    private static final int IDLE_MS = 60000;

    private final PhoneTv tv;
    private final byte[] secret;
    private final ServerSocket socket = new ServerSocket();
    private final ThreadPoolExecutor workers =
            new ThreadPoolExecutor(0, 24, 30, TimeUnit.SECONDS, new SynchronousQueue<Runnable>());

    /** Phones keep their connections open, and turning the remote off has to end those too. */
    private final Set<Socket> open = Collections.newSetFromMap(new ConcurrentHashMap<Socket, Boolean>());

    private static final class Request {
        String method;
        String path;
        final Map<String, String> query = new HashMap<>();
        final Map<String, String> headers = new HashMap<>();
        byte[] body = new byte[0];
    }

    private static final class Reply {
        final int status;
        final String type;
        final byte[] body;
        String extra = "Cache-Control: no-store\r\n";

        Reply(int status, String type, byte[] body) {
            this.status = status;
            this.type = type;
            this.body = body;
        }
    }

    /** @param secret what a phone must present; it gets it by scanning the code on the TV */
    PhoneServer(PhoneTv tv, String secret, int port) throws IOException {
        this.tv = tv;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(port));
    }

    int port() {
        return socket.getLocalPort();
    }

    void start() {
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                acceptAll();
            }
        }, "phone-server");
        thread.setDaemon(true);
        thread.start();
    }

    private void acceptAll() {
        while (!socket.isClosed()) {
            final Socket client;
            try {
                client = socket.accept();
            } catch (IOException e) {
                pause();
                continue;
            }
            if (!isHome(client.getInetAddress())) {
                shut(client);
                continue;
            }
            try {
                workers.execute(new Runnable() {
                    @Override
                    public void run() {
                        serve(client);
                    }
                });
            } catch (RejectedExecutionException e) {
                shut(client);
            }
        }
    }

    private static void pause() {
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean isHome(InetAddress address) {
        byte[] raw = address.getAddress();
        boolean uniqueLocal = raw.length == 16 && (raw[0] & 0xfe) == 0xfc;
        return address.isSiteLocalAddress() || address.isLinkLocalAddress()
                || address.isLoopbackAddress() || uniqueLocal;
    }

    private void serve(Socket client) {
        open.add(client);
        try {
            if (socket.isClosed()) {
                return;
            }
            client.setTcpNoDelay(true);
            client.setSoTimeout(IDLE_MS);
            InputStream in = new BufferedInputStream(client.getInputStream());
            OutputStream out = client.getOutputStream();
            while (true) {
                Request request = read(in);
                if (request == null) {
                    return;
                }
                Reply reply;
                try {
                    reply = answer(request);
                } catch (JSONException | RuntimeException e) {
                    reply = text(500, "error");
                }
                boolean close = "close".equalsIgnoreCase(request.headers.get("connection"));
                write(out, reply, close);
                if (close) {
                    return;
                }
            }
        } catch (IOException e) {
            // The phone went away, or sent something that is not HTTP.
        } finally {
            open.remove(client);
            shut(client);
        }
    }

    /** The page is opened by name, but may call by address when the name is not answered. */
    private Reply answer(Request r) throws JSONException {
        Reply reply = r.method.equals("OPTIONS") ? text(200, "") : answerSame(r);
        String origin = r.headers.get("origin");
        if (r.path.startsWith("/api/") && ("http://" + tv.name() + ":" + port()).equals(origin)) {
            reply.extra += "Access-Control-Allow-Origin: " + origin + "\r\nAccess-Control-Allow-Headers: X-Key\r\n"
                    + "Access-Control-Max-Age: 600\r\n";
        }
        return reply;
    }

    private Reply answerSame(Request r) throws JSONException {
        boolean get = r.method.equals("GET");
        if (get && r.path.equals("/ping")) {
            // Lets the page look for the box under its name, from the page opened by address.
            Reply reply = text(200, tv.name());
            reply.extra += "Access-Control-Allow-Origin: *\r\n";
            return reply;
        }
        if (!r.path.startsWith("/api/")) {
            return get ? file(r.path) : text(405, "method");
        }
        String key = r.headers.get("x-key");
        if (key == null && r.path.equals("/api/icon")) {
            key = r.query.get("k");
        }
        if (key == null || !MessageDigest.isEqual(secret, key.getBytes(StandardCharsets.UTF_8))) {
            return text(403, "key");
        }
        String body = new String(r.body, StandardCharsets.UTF_8);
        switch (r.method + " " + r.path) {
            case "GET /api/state":
                return json(new JSONObject().put("on", tv.isOn()).put("paired", tv.isPaired()).put("address", tv.address()));
            case "GET /api/apps":
                JSONArray apps = new JSONArray();
                for (PhoneTv.App app : tv.apps()) {
                    apps.put(new JSONObject().put("id", app.id).put("name", app.name));
                }
                return json(new JSONObject().put("apps", apps));
            case "GET /api/icon":
                String id = r.query.get("app");
                byte[] png = id == null ? null : tv.icon(id);
                if (png == null) {
                    return text(404, "app");
                }
                Reply icon = new Reply(200, "image/png", png);
                icon.extra = "Cache-Control: private, max-age=86400\r\n";
                return icon;
            case "POST /api/key":
                return answer(tv.press(body));
            case "POST /api/open":
                return answer(tv.open(body));
            case "POST /api/text":
                return answer(tv.type(body));
            case "POST /api/pair":
                return answer(tv.startPairing());
            case "POST /api/code":
                return answer(tv.finishPairing(body));
            default:
                return text(404, "path");
        }
    }

    private Reply file(String path) {
        String name = path.equals("/") ? "index.html" : path.substring(1);
        if (!name.matches("[a-z0-9-]+\\.[a-z0-9]+")) {
            return text(404, "path");
        }
        byte[] data = tv.asset(name);
        if (data == null) {
            return text(404, "path");
        }
        Reply reply = new Reply(200, type(name), data);
        if (name.equals("index.html")) {
            reply.extra += "Content-Security-Policy: default-src 'self'; img-src 'self' http:; style-src 'self' 'unsafe-inline';"
                    + " connect-src 'self' http:; frame-ancestors 'none'\r\n"
                    + "Referrer-Policy: no-referrer\r\n";
        } else if (name.endsWith(".ttf") || name.endsWith(".webp")) {
            reply.extra = "Cache-Control: max-age=604800\r\n";
        } else {
            reply.extra = "Cache-Control: no-cache\r\n";
        }
        return reply;
    }

    private static String type(String name) {
        switch (name.substring(name.lastIndexOf('.') + 1)) {
            case "html":
                return "text/html; charset=utf-8";
            case "css":
                return "text/css; charset=utf-8";
            case "js":
                return "text/javascript; charset=utf-8";
            case "png":
                return "image/png";
            case "webp":
                return "image/webp";
            case "ttf":
                return "font/ttf";
            default:
                return "application/octet-stream";
        }
    }

    private static Reply answer(String problem) {
        return problem == null ? text(200, "ok") : text(409, problem);
    }

    private static Reply json(JSONObject value) {
        return new Reply(200, "application/json; charset=utf-8", value.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static Reply text(int status, String value) {
        return new Reply(status, "text/plain; charset=utf-8", value.getBytes(StandardCharsets.UTF_8));
    }

    /** @return null when the phone closed the connection between requests */
    private static Request read(InputStream in) throws IOException {
        String line = readLine(in);
        if (line == null) {
            return null;
        }
        String[] parts = line.split(" ");
        if (parts.length != 3 || !parts[1].startsWith("/")) {
            throw new IOException("bad request");
        }
        Request r = new Request();
        r.method = parts[0];
        int mark = parts[1].indexOf('?');
        r.path = mark < 0 ? parts[1] : parts[1].substring(0, mark);
        if (mark >= 0) {
            for (String pair : parts[1].substring(mark + 1).split("&")) {
                int equals = pair.indexOf('=');
                if (equals > 0) {
                    r.query.put(pair.substring(0, equals), decode(pair.substring(equals + 1)));
                }
            }
        }
        for (int i = 0; ; i++) {
            line = readLine(in);
            if (line == null || i > MAX_HEADERS) {
                throw new IOException("bad headers");
            }
            if (line.isEmpty()) {
                break;
            }
            int colon = line.indexOf(':');
            if (colon > 0) {
                r.headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
            }
        }
        if (r.headers.containsKey("transfer-encoding")) {
            throw new IOException("chunked body");
        }
        String length = r.headers.get("content-length");
        if (length != null) {
            r.body = readBody(in, length);
        }
        return r;
    }

    private static byte[] readBody(InputStream in, String length) throws IOException {
        int size;
        try {
            size = Integer.parseInt(length);
        } catch (NumberFormatException e) {
            throw new IOException("bad length", e);
        }
        if (size < 0 || size > MAX_BODY) {
            throw new IOException("bad length");
        }
        byte[] body = new byte[size];
        for (int at = 0; at < size; ) {
            int n = in.read(body, at, size - at);
            if (n < 0) {
                throw new EOFException();
            }
            at += n;
        }
        return body;
    }

    private static String decode(String value) throws IOException {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (IllegalArgumentException e) {
            throw new IOException("bad query", e);
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        while (true) {
            int b = in.read();
            if (b < 0) {
                if (line.size() == 0) {
                    return null;
                }
                throw new EOFException();
            }
            if (b == '\n') {
                String s = line.toString("ISO-8859-1");
                return s.endsWith("\r") ? s.substring(0, s.length() - 1) : s;
            }
            if (line.size() >= MAX_LINE) {
                throw new IOException("line too long");
            }
            line.write(b);
        }
    }

    private static void write(OutputStream out, Reply reply, boolean close) throws IOException {
        String head = "HTTP/1.1 " + reply.status + (reply.status == 200 ? " OK" : " Error") + "\r\n"
                + "Content-Type: " + reply.type + "\r\n"
                + "Content-Length: " + reply.body.length + "\r\n"
                + "X-Content-Type-Options: nosniff\r\n"
                + reply.extra
                + (close ? "Connection: close\r\n" : "")
                + "\r\n";
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.write(head.getBytes(StandardCharsets.ISO_8859_1));
        all.write(reply.body);
        out.write(all.toByteArray());
        out.flush();
    }

    private static void shut(Socket client) {
        try {
            client.close();
        } catch (IOException e) {
            // Nothing left to release.
        }
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException e) {
            // Nothing left to release.
        }
        for (Socket client : open) {
            shut(client);
        }
        workers.shutdownNow();
    }
}
