package com.gresoft.carlauncher;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.location.Location;
import android.view.MotionEvent;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.Projection;
import org.osmdroid.views.overlay.Overlay;

/** Dibuja ruta, destino, lugares guardados y posicion del auto (sin depender de recursos de osmdroid). */
final class RouteOverlay extends Overlay {

    interface LongPress {
        void onLongPress(GeoPoint point);
    }

    private final NavState nav;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Point pt = new Point();
    private final float density;
    private final boolean full;
    private Location me;
    private LongPress longPress;

    /** full: pantalla de mapa (dibuja el auto y los lugares guardados); si no, solo ruta y destino. */
    RouteOverlay(NavState nav, float density, boolean full) {
        this.nav = nav;
        this.density = density;
        this.full = full;
    }

    void setLongPress(LongPress l) {
        longPress = l;
    }

    void setMyLocation(Location l) {
        me = l;
    }

    @Override
    public boolean onLongPress(MotionEvent e, MapView map) {
        if (longPress == null) return false;
        longPress.onLongPress((GeoPoint) map.getProjection().fromPixels((int) e.getX(), (int) e.getY()));
        return true;
    }

    @Override
    public void draw(Canvas c, MapView map, boolean shadow) {
        if (shadow) return;
        Projection pr = map.getProjection();
        if (nav.route().size() > 1) {
            path.reset();
            boolean first = true;
            for (GeoPoint g : nav.route()) {
                pr.toPixels(g, pt);
                if (first) path.moveTo(pt.x, pt.y);
                else path.lineTo(pt.x, pt.y);
                first = false;
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(10 * density);
            paint.setColor(0xFF1D4ED8);
            c.drawPath(path, paint);
            paint.setStrokeWidth(5 * density);
            paint.setColor(0xFF38BDF8);
            c.drawPath(path, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        if (full) {
            for (NavState.Place place : nav.saved()) dot(c, pr, place.point(), 0xFFF59E0B, 7);
        }
        if (nav.destination() != null) dot(c, pr, nav.destination().point(), 0xFFEF4444, 11);
        if (full && me != null) {
            pr.toPixels(new GeoPoint(me.getLatitude(), me.getLongitude()), pt);
            c.save();
            // El lienzo ya gira con el mapa: se dibuja la flecha segun el rumbo real
            c.rotate(me.hasBearing() ? me.getBearing() : 0, pt.x, pt.y);
            float s = 16 * density;
            path.reset();
            path.moveTo(pt.x, pt.y - s);
            path.lineTo(pt.x + s * 0.72f, pt.y + s * 0.8f);
            path.lineTo(pt.x, pt.y + s * 0.42f);
            path.lineTo(pt.x - s * 0.72f, pt.y + s * 0.8f);
            path.close();
            paint.setColor(0xFF22D3EE);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * density);
            paint.setColor(0xFFFFFFFF);
            c.drawPath(path, paint);
            c.restore();
        }
    }

    private void dot(Canvas c, Projection pr, GeoPoint g, int color, float radiusDp) {
        pr.toPixels(g, pt);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(pt.x, pt.y, (radiusDp + 3) * density, paint);
        paint.setColor(color);
        c.drawCircle(pt.x, pt.y, radiusDp * density, paint);
    }
}
