package com.teamviewer.host.market;

import android.app.*;
import android.content.*;
import android.os.*;
import android.util.Log;

/** Behaves like TeamViewer Host as far as Einfach Start sees it: a new connection starts the waiting service. */
public class Host extends Activity {
    static boolean broken;

    public static class Api extends Service {
        @Override public IBinder onBind(Intent i) {
            Log.i("FakeTeamViewer", "connected" + (broken ? ", but broken" : ""));
            if (!broken) startForegroundService(new Intent(this, Waiting.class));
            return new Binder();
        }
    }

    public static class Waiting extends Service {
        @Override public IBinder onBind(Intent i) { return null; }
        @Override public int onStartCommand(Intent i, int flags, int id) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("w", "Wartet", NotificationManager.IMPORTANCE_LOW));
            startForeground(8, new Notification.Builder(this, "w").setSmallIcon(android.R.drawable.ic_menu_share).setContentTitle("Wartet").setOngoing(true).build());
            Log.i("FakeTeamViewer", "waiting");
            return START_NOT_STICKY;
        }
    }

    /** "stop" ends the waiting, "break" also lets the next connections fail, "mend" ends that. */
    public static class Order extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            String what = String.valueOf(i.getAction());
            Log.i("FakeTeamViewer", "order: " + what);
            broken = what.equals("break");
            if (!what.equals("mend")) c.stopService(new Intent(c, Waiting.class));
        }
    }
}
