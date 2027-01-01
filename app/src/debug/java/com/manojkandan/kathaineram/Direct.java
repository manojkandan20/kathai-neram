package com.manojkandan.kathaineram;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Only for the APK the owner hands out himself, never in the Play Store app.
 * A parent pays the owner's UPI ID, sends this phone's code, and gets back a signed unlock code.
 * The app holds only the public key, so nobody can make unlock codes from the APK.
 */
final class Direct {
    static final boolean ON = true;
    private static final String KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAERhMcKs5xaXVLWUCg3+Yd/Zk8elmZQ3yM+gHLuaFs6dMdo6Cha0mljLoP4bOr9aZbEbrACPp3mAuR/Pl9V7/rLA==";
    private static final String ABC = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    static String price() { return "\u20B9149"; }

    @SuppressLint("HardwareIds")
    static String code(Context c) {
        try {
            String id = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID);
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("kathai-neram|" + id).getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(i == 4 ? "-" : "").append(ABC.charAt(h[i] & 31));
            return b.toString();
        } catch (GeneralSecurityException e) { return "0000-0000"; }
    }

    static String info(Context c) {
        try {
            return new JSONObject().put("code", code(c)).put("upi", BuildConfig.UPI_ID).put("phone", BuildConfig.PAY_PHONE).put("apps", apps(c)).toString();
        } catch (JSONException e) { return "{}"; }
    }

    private static final String[][] APPS = {{"gpay", "com.google.android.apps.nbu.paisa.user"}, {"phonepe", "com.phonepe.app"}, {"paytm", "net.one97.paytm"}};

    private static JSONArray apps(Context c) {
        JSONArray found = new JSONArray();
        for (String[] a : APPS) if (c.getPackageManager().getLaunchIntentForPackage(a[1]) != null) found.put(a[0]);
        return found;
    }

    /** Only opens the app. UPI apps refuse ready-filled links to a personal UPI ID, so the parent pastes it there. */
    static void open(Activity act, String app) {
        for (String[] a : APPS) {
            if (!a[0].equals(app)) continue;
            Intent i = act.getPackageManager().getLaunchIntentForPackage(a[1]);
            if (i != null) act.startActivity(i);
        }
    }

    static boolean verify(String code, String text) {
        try {
            byte[] s = Base64.getUrlDecoder().decode(text);
            if (s.length != 64) return false;
            byte[] r = new BigInteger(1, Arrays.copyOfRange(s, 0, 32)).toByteArray(), t = new BigInteger(1, Arrays.copyOfRange(s, 32, 64)).toByteArray();
            byte[] d = new byte[6 + r.length + t.length];
            d[0] = 0x30; d[1] = (byte) (4 + r.length + t.length); d[2] = 2; d[3] = (byte) r.length;
            System.arraycopy(r, 0, d, 4, r.length);
            d[4 + r.length] = 2; d[5 + r.length] = (byte) t.length;
            System.arraycopy(t, 0, d, 6 + r.length, t.length);
            Signature v = Signature.getInstance("SHA256withECDSA");
            v.initVerify(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(KEY))));
            v.update(("kn1:" + code).getBytes(StandardCharsets.UTF_8));
            return v.verify(d);
        } catch (GeneralSecurityException | IllegalArgumentException e) { return false; }
    }

    static boolean owned(Context c) {
        String k = c.getSharedPreferences("store", Context.MODE_PRIVATE).getString("unlock", "");
        return !k.isEmpty() && verify(code(c), k);
    }

    /** Takes the whole pasted message and looks for the code inside it. */
    static boolean unlock(Context c, String text) {
        if (text == null || text.length() > 4000) return false;
        for (String w : text.split("[^A-Za-z0-9_-]+")) {
            if (w.length() != 86 || !verify(code(c), w)) continue;
            c.getSharedPreferences("store", Context.MODE_PRIVATE).edit().putString("unlock", w).apply();
            return true;
        }
        return false;
    }

    static void chat(Activity a, String text) {
        Intent i = BuildConfig.PAY_PHONE.isEmpty()
                ? Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
                : new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + BuildConfig.PAY_PHONE + "?text=" + Uri.encode(text)));
        try { a.startActivity(i); } catch (ActivityNotFoundException e) { /* no app to send with: the code can still be copied */ }
    }

    private Direct() { }
}
