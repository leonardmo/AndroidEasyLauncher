package com.whatsapp;

import android.app.*;
import android.content.*;
import android.os.*;
import android.text.*;
import android.util.Log;
import android.view.*;
import android.widget.*;

/** Stands in for WhatsApp on the emulators: same ids and button names, but nobody is called or written to. */
public class Chat extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); show(getIntent()); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); show(i); }

    /** Chats as WhatsApp hands them to the home screen. adb shell am start -n com.whatsapp/.Chat --ez nochats true   takes them away. */
    private void chats(boolean there) {
        android.content.pm.ShortcutManager m = getSystemService(android.content.pm.ShortcutManager.class);
        m.removeAllDynamicShortcuts();
        if (there) m.addDynamicShortcuts(java.util.List.of(new android.content.pm.ShortcutInfo.Builder(this, NUMBER + "@g.us")
            .setShortLabel(group()).setCategories(java.util.Set.of("com.whatsapp.sharing.category.SHARE_TARGET_DEFAULT")).setLongLived(true)
            .setIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/" + NUMBER), this, Chat.class)).build()));
    }

    /** A made-up group. */
    private static final String FIRST = "Hilfe am Tablet", NUMBER = "120363000000000001";

    /** adb shell am start -n com.whatsapp/.Chat --es group "Neuer Name"   renames it. */
    private String group() { return getSharedPreferences("group", 0).getString("name", FIRST); }

    private void show(Intent i) {
        if (i.hasExtra("group")) getSharedPreferences("group", 0).edit().putString("name", i.getStringExtra("group")).commit();
        chats(!i.getBooleanExtra("nochats", false));
        // adb shell am start -n com.whatsapp/.Chat --es message "Hallo"   lets a message arrive.
        if (i.hasExtra("message")) { message(i.getStringExtra("message")); finish(); return; }
        // adb shell am start -n com.whatsapp/.Chat --es missed "Anna"   has somebody call in vain.
        if (i.hasExtra("missed")) { missed(i.getStringExtra("missed")); finish(); return; }
        boolean shared = Intent.ACTION_SEND.equals(i.getAction());
        if (shared && !"text/plain".equals(i.getType())) { picture(i); return; }
        String number = shared ? String.valueOf(i.getStringExtra("jid")).split("@")[0] : i.getData() == null ? "" : i.getData().getLastPathSegment();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(20, 80, 20, 200);
        TextView name = new TextView(this);
        name.setId(R.id.conversation_contact_name);
        // Numbers ending in 9 open the wrong chat, to see that nothing is pressed there.
        name.setText(number.startsWith(NUMBER) ? group() : number.endsWith("9") ? "Jemand Anders" : "+" + number);
        page.addView(name);
        for (String kind : new String[] {"Videoanruf", "Sprachanruf"}) {
            ImageButton call = new ImageButton(this);
            call.setContentDescription(kind);
            call.setImageResource(android.R.drawable.ic_menu_call);
            call.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage(kind + " starten?")
                .setNegativeButton("Abbrechen", null).setPositiveButton("Anrufen", (d, w) -> { done(kind + " " + number); running();
                    // The page of the call: numbers ending in 6 get it after 5 seconds, in 7 only over the notification.
                    if (!number.endsWith("7")) new Handler(Looper.getMainLooper()).postDelayed(() -> startActivity(new Intent(this, Call.class)), number.endsWith("6") ? 5000 : 300); }).show());
            page.addView(call);
        }
        TextView log = new TextView(this);
        page.addView(log);
        EditText entry = new EditText(this);
        entry.setId(R.id.entry);
        entry.setHint("Nachricht");
        page.addView(entry);
        Button send = new Button(this);
        send.setId(R.id.send);
        send.setText(">");
        send.setVisibility(View.GONE);
        send.setOnClickListener(v -> { done("Gesendet an " + number + ": " + entry.getText()); log.setText(entry.getText()); entry.setText(""); });
        page.addView(send);
        // Numbers ending in 8 cannot send, to see what she is told then.
        if (number.endsWith("8")) send.setId(View.NO_ID);
        entry.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            public void onTextChanged(CharSequence s, int a, int c, int d) { }
            public void afterTextChanged(Editable s) { send.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE); }
        });
        setContentView(page);
        entry.requestFocus(); // as the real one does with a keyboard attached
        String text = shared ? i.getStringExtra(Intent.EXTRA_TEXT) : i.getData() == null ? null : i.getData().getQueryParameter("text");
        if (text != null && !number.endsWith("9")) entry.setText(text);
    }

    /** The page with a picture before it is sent. Numbers as above: ending in 9 for somebody else, in 8 without an arrow. */
    private void picture(Intent i) {
        String number = String.valueOf(i.getStringExtra("jid")).split("@")[0];
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(20, 80, 20, 200);
        TextView name = new TextView(this);
        name.setText(String.valueOf(i.getStringExtra("jid")).endsWith("@g.us") ? group() : number.endsWith("9") ? "Jemand Anders" : "+" + number);
        page.addView(name);
        Button send = new Button(this);
        if (!number.endsWith("8")) send.setId(R.id.send);
        send.setText(">");
        send.setOnClickListener(v -> { page.removeView(send); done("Bild gesendet an " + number + ": " + i.getStringExtra(Intent.EXTRA_TEXT)); });
        page.addView(send);
        ImageView picture = new ImageView(this);
        picture.setImageURI(i.getParcelableExtra(Intent.EXTRA_STREAM));
        page.addView(picture);
        setContentView(page);
    }

    private void message(String text) {
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("chat", "Nachrichten", NotificationManager.IMPORTANCE_DEFAULT));
        Intent chat = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/4915155500012"), this, Chat.class);
        Person berta = new Person.Builder().setName("Berta").build();
        m.notify(2, new Notification.Builder(this, "chat").setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentIntent(PendingIntent.getActivity(this, 3, chat, PendingIntent.FLAG_IMMUTABLE))
            .setStyle(new Notification.MessagingStyle(berta).setConversationTitle("Berta").addMessage(text, System.currentTimeMillis(), berta)).build());
    }

    private void missed(String name) {
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("missed", "Verpasste Anrufe", NotificationManager.IMPORTANCE_DEFAULT));
        m.notify(4, new Notification.Builder(this, "missed").setSmallIcon(android.R.drawable.ic_menu_call).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(this, 5, new Intent(this, Chat.class), PendingIntent.FLAG_IMMUTABLE))
            .setContentTitle(name).setContentText("Verpasster Sprachanruf").build());
    }

    /** The notification of a running call, with WhatsApp's way to end it. */
    private void running() {
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("call", "Anruf", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent end = PendingIntent.getBroadcast(this, 1, new Intent(this, HangUp.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 2, new Intent(this, Call.class), PendingIntent.FLAG_IMMUTABLE);
        m.notify(1, new Notification.Builder(this, "call").setSmallIcon(android.R.drawable.ic_menu_call).setContentTitle("Anruf")
            .setCategory(Notification.CATEGORY_CALL).setOngoing(true).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null, "Auflegen", end).build()).build());
    }

    public static class Call extends Activity {
        @Override protected void onCreate(Bundle b) {
            super.onCreate(b);
            Log.i("FakeWhatsApp", "Anrufseite");
            TextView text = new TextView(this);
            text.setText("Anruf läuft");
            text.setTextSize(60);
            text.setPadding(40, 200, 0, 0);
            setContentView(text);
        }
    }

    public static class HangUp extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            c.getSystemService(NotificationManager.class).cancel(1);
            Log.i("FakeWhatsApp", "Aufgelegt");
        }
    }

    private void done(String what) {
        Log.i("FakeWhatsApp", what);
        Toast.makeText(this, what, Toast.LENGTH_LONG).show();
    }
}
