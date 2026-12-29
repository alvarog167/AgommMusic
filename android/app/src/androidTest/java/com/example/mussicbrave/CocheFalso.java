package com.example.mussicbrave;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * Dice «estoy conectado al coche» como lo haría Android Auto. Se cambia desde el ordenador (0: no, 2: sí):
 * adb shell content call --uri content://androidx.car.app.connection --method pon --arg 2
 * En Java porque corre en la app de las pruebas, que no lleva las bibliotecas de Kotlin.
 */
public class CocheFalso extends ContentProvider {
    private static final String STATE = "CarConnectionState";

    private android.content.SharedPreferences prefs() { return getContext().getSharedPreferences("coche", 0); }

    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        MatrixCursor c = new MatrixCursor(new String[]{STATE});
        c.addRow(new Object[]{prefs().getInt(STATE, 0)});
        return c;
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        prefs().edit().putInt(STATE, Integer.parseInt(arg)).commit();
        getContext().sendBroadcast(new Intent("androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"));
        return Bundle.EMPTY;
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String where, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { return 0; }
}
