package io.github.nirtv.home;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Lets apps signed with the same key send keys to the TV:
 * call("tv_key", "178") opens the input menu; 19-23 and 4 steer it. The result's "error" is null
 * on success. call("stay_reachable") keeps the calling app's network on in standby. It waits for the TV link, so it must not be called on a main thread.
 */
public final class ControlProvider extends ContentProvider {
    private static final long WAIT_SECONDS = 10;
    /**
     * Sent by a caller that knows that the inputs may be listed on the box's own screen, and sent back
     * when they are. The arrows then belong to the box, and not to a menu of the TV.
     */
    private static final String BOX_MENU = "box_menu";

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (getContext().getPackageManager().checkSignatures(Binder.getCallingUid(), Process.myUid())
                != PackageManager.SIGNATURE_MATCH) {
            throw new SecurityException("Not signed with the same key");
        }
        Bundle result = new Bundle();
        InputWay way = InputWay.saved(getContext());
        if ("tv_key".equals(method) && String.valueOf(ButtonLogic.KEY_TV_INPUT).equals(arg)
                && way != null && way.isNetwork() && extras != null && extras.getBoolean(BOX_MENU)
                && ButtonService.openInputList()) {
            result.putBoolean(BOX_MENU, true);
            return result;
        }
        if ("stay_reachable".equals(method)) {
            // The system checks this name against the caller.
            final String app = getCallingPackage();
            result.putString("error", app == null ? "No calling app" : ask(new Request() {
                @Override
                public void send(TvLink link, TvLink.Callback callback) {
                    link.stayReachable(app, callback);
                }
            }));
            return result;
        }
        result.putString("error", "tv_key".equals(method) ? sendKey(arg) : "Unknown method: " + method);
        return result;
    }

    private String sendKey(String arg) {
        final int key;
        try {
            key = Integer.parseInt(arg);
        } catch (NumberFormatException e) {
            return "Not a key code: " + arg;
        }
        if (!allowed(key)) {
            return "Key not allowed: " + key;
        }
        final InputWay way = key == ButtonLogic.KEY_TV_INPUT ? InputWay.saved(getContext()) : null;
        if (way != null && way.isNetwork()) {
            return "בחירת הכניסה נפתחת עם הכפתור " + Box.button() + " בשלט של הסטרימר.";
        }
        if (way != null) {
            // The button logic lives on the main thread.
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    ButtonService.inputOpened(way);
                }
            });
        }
        return ask(new Request() {
            @Override
            public void send(TvLink link, TvLink.Callback callback) {
                link.openInput(way == null ? "key " + key : way.command, callback);
            }
        });
    }

    private interface Request {
        void send(TvLink link, TvLink.Callback callback);
    }

    /** Sends it and waits. @return what went wrong, or null */
    private String ask(Request request) {
        final BlockingQueue<String> reply = new ArrayBlockingQueue<>(1);
        request.send(TvLink.get(getContext()), new TvLink.Callback() {
            @Override
            public void done(String error) {
                reply.offer(error == null ? "" : error);
            }
        });
        try {
            String error = reply.poll(WAIT_SECONDS, TimeUnit.SECONDS);
            return error == null ? "הטלוויזיה לא ענתה בזמן." : error.isEmpty() ? null : error;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "Interrupted";
        }
    }

    static boolean allowed(int key) {
        return key == ButtonLogic.KEY_TV_INPUT || key == ButtonLogic.KEY_BACK
                || key >= ButtonLogic.KEY_UP && key <= ButtonLogic.KEY_CENTER;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String where, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String where, String[] args) {
        return 0;
    }
}
