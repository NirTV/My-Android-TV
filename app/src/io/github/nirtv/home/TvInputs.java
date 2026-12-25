package io.github.nirtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;

/** The TV's inputs over the home network: finds the TV, pairs with it once, and changes the input. */
final class TvInputs {
    interface Callback {
        void ready();

        /** The TV shows a code. {@link #enter} continues. */
        void codeNeeded(boolean wrongBefore);

        void failed(String error);
    }

    interface ListCallback {
        /** @param inputs empty when the TV did not answer */
        void done(List<HisenseTv.Input> inputs);
    }

    /** The way that {@link InputWay} calls this. */
    static final String WAY = "wifi";
    private static TvInputs instance;

    private final SharedPreferences prefs;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Open only while a code is awaited. Used by the worker alone. */
    private HisenseTv pairing;
    /** The TV was sent to another input from here. Used by the main thread alone. */
    private boolean away;

    static synchronized TvInputs get(Context context) {
        if (instance == null) {
            instance = new TvInputs(context.getApplicationContext());
        }
        return instance;
    }

    private TvInputs(Context context) {
        prefs = context.getSharedPreferences("tv", Context.MODE_PRIVATE);
    }

    /** As the TV last listed them. */
    List<HisenseTv.Input> known() {
        List<HisenseTv.Input> inputs = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(prefs.getString("inputs", "[]"));
            for (int i = 0; i + 1 < saved.length(); i += 2) {
                inputs.add(new HisenseTv.Input(saved.getString(i), saved.getString(i + 1)));
            }
        } catch (JSONException e) {
            inputs.clear();
        }
        return inputs;
    }

    /** The input this box is in, null while unknown. */
    String own() {
        return prefs.getString("own", null);
    }

    void setOwn(String id) {
        prefs.edit().putString("own", id).apply();
    }

    boolean isAway() {
        return away;
    }

    /** Reads the list from the TV, pairing first when the TV asks for that. */
    void load(final Callback callback) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                stopPairing();
                try {
                    HisenseTv tv = connect();
                    pairing = tv;
                    list(tv, false, callback);
                } catch (IOException e) {
                    fail(callback, e);
                }
            }
        });
    }

    /** Asks a TV that was paired before for its inputs and what is on, without a word to the person. */
    void peek(final ListCallback callback) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final List<HisenseTv.Input> inputs = new ArrayList<>();
                String host = prefs.getString("host", null);
                String device = prefs.getString("device", null);
                if (pairing == null && host != null && device != null) {
                    try (HisenseTv tv = HisenseTv.connect(host, port, device)) {
                        if (tv.ask()) {
                            inputs.addAll(tv.inputs);
                        } else {
                            // It forgot this box and shows a code now. Not again before the person asks for it.
                            prefs.edit().remove("inputs").apply();
                        }
                    } catch (IOException e) {
                        Log.w("NirTV", "tv: " + e);
                    }
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.done(inputs);
                    }
                });
            }
        });
    }

    void enter(final String code, final Callback callback) {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (pairing == null) {
                        throw new IOException("closed");
                    }
                    boolean right = pairing.enter(code);
                    list(pairing, !right, callback);
                } catch (IOException e) {
                    fail(callback, e);
                }
            }
        });
    }

    /** Lets go of the TV when the person leaves before typing the code. */
    void cancel() {
        worker.execute(new Runnable() {
            @Override
            public void run() {
                stopPairing();
            }
        });
    }

    void change(final String id, final Callback callback) {
        away = !id.equals(own());
        worker.execute(new Runnable() {
            @Override
            public void run() {
                try (HisenseTv tv = connect()) {
                    if (tv.change(id)) {
                        post(callback, 0, null);
                    } else {
                        throw new IOException("the TV wants its code again");
                    }
                } catch (IOException e) {
                    fail(callback, e);
                }
            }
        });
    }

    /** Brings the TV back to this box. */
    void back(Callback callback) {
        String own = own();
        if (own != null) {
            change(own, callback);
        }
    }

    private void list(HisenseTv tv, boolean wrongBefore, Callback callback) throws IOException {
        if (!tv.ask()) {
            post(callback, wrongBefore ? 2 : 1, null);
            return;
        }
        JSONArray inputs = new JSONArray();
        for (HisenseTv.Input input : tv.inputs) {
            inputs.put(input.id).put(input.name);
        }
        SharedPreferences.Editor edit = prefs.edit().putString("inputs", inputs.toString());
        if (tv.current != null && own() == null) {
            // The list is asked for from this box's own screen, so that is what the TV shows.
            edit.putString("own", tv.current);
        }
        edit.apply();
        stopPairing();
        post(callback, 0, null);
    }

    private HisenseTv connect() throws IOException {
        String device = prefs.getString("device", null);
        if (device == null) {
            // Shaped like the network address that the TV expects here, marked as made up.
            byte[] random = new byte[5];
            new SecureRandom().nextBytes(random);
            StringBuilder name = new StringBuilder("02");
            for (byte b : random) {
                name.append(String.format(":%02X", b));
            }
            device = name.append("$normal").toString();
            prefs.edit().putString("device", device).commit();
        }
        String host = prefs.getString("host", null);
        if (host != null) {
            try {
                return HisenseTv.connect(host, port, device);
            } catch (IOException e) {
                // It may have a new address.
            }
        }
        String found = TvSearch.search(port);
        if (found == null) {
            throw new IOException("לא מצאתי את הטלוויזיה ברשת. ודא שהיא מחוברת לאותה רשת כמו הסטרימר.");
        }
        HisenseTv tv = HisenseTv.connect(found, port, device);
        prefs.edit().putString("host", found).apply();
        return tv;
    }

    /** Changed only by the tests. */
    static int port = HisenseTv.PORT;

    private void stopPairing() {
        if (pairing != null) {
            pairing.close();
            pairing = null;
        }
    }

    private void fail(Callback callback, IOException e) {
        Log.w("NirTV", "tv: " + e);
        stopPairing();
        post(callback, 3, String.valueOf(e.getMessage()));
    }

    private void post(final Callback callback, final int what, final String error) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (what == 0) {
                    callback.ready();
                } else if (what == 3) {
                    callback.failed(error);
                } else {
                    callback.codeNeeded(what == 2);
                }
            }
        });
    }
}
