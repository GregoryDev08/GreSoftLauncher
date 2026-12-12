package com.gresoft.carlauncher;

import android.content.Context;
import android.widget.ImageView;

/** Ilustracion de fondo de un tema, recortada para llenar la pantalla (ver tools/make_backgrounds.py). */
final class Backdrop {

    private Backdrop() { }

    static ImageView of(Context c, int drawableRes) {
        ImageView v = new ImageView(c);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setImageResource(drawableRes);
        v.setTag("0,0,100,100");
        return v;
    }
}
