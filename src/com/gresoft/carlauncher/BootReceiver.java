package com.gresoft.carlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Al encender la radio (arranque normal o "encendido rapido" de las radios chinas que salen del reposo sin
 * reiniciar Android): arranca el servicio del odometro y, si el usuario lo activo en Ajustes, abre GreSoft.
 */
public class BootReceiver extends BroadcastReceiver {

    static final String PREF = "open_on_boot";

    @Override
    public void onReceive(Context c, Intent i) {
        try {
            c.startService(new Intent(c, Odometer.class));
        } catch (RuntimeException ignored) {
        }
        if (c.getSharedPreferences("launcher_prefs_boot", Context.MODE_PRIVATE).getBoolean(PREF, false)) {
            try {
                c.startActivity(new Intent(c, WebHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException ignored) {
            }
        }
    }
}
