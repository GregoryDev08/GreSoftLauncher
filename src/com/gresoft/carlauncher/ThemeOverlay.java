package com.gresoft.carlauncher;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.view.View;

/** Capa de presentacion de un estilo de inicio alterno. WebHomeActivity le empuja los datos; nunca contiene logica de negocio. */
interface ThemeOverlay {
    View asView();

    void refresh();

    void invalidateCar();

    void setSpeed(int kmh);

    void setClock(CharSequence time, CharSequence day);

    void setNav(Drawable icon, CharSequence name);

    void setWeather(Weather w);

    void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing);

    void setProgress(float fraction, CharSequence elapsed, CharSequence remaining);

    void onLocation(Location l);

    /** La actividad esta visible (true) u oculta (false): las capas animadas arrancan/paran sus temporizadores. */
    default void setActive(boolean on) { }

    /** Libera lo que la capa tomo prestado de la pantalla clasica (p. ej. el mapa). */
    void release();
}
