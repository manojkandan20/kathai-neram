package com.manojkandan.kathaineram;

import android.app.Activity;
import android.content.Context;

/** The Play Store app sells only through Google Play, so there is nothing here. */
final class Direct {
    static final boolean ON = false;
    static String price() { return ""; }
    static String info(Context c) { return "{}"; }
    static boolean owned(Context c) { return false; }
    static boolean unlock(Context c, String text) { return false; }
    static void chat(Activity a, String text) { }
    static void open(Activity a, String app) { }
    private Direct() { }
}
