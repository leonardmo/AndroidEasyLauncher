package com.whatsapp;

import android.app.*;
import android.content.Intent;
import android.os.*;
import android.text.*;
import android.util.Log;
import android.view.*;
import android.widget.*;

/** Stands in for WhatsApp on the emulators: same ids and button names, but nobody is called or written to. */
public class Chat extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); show(getIntent()); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); show(i); }

    private void show(Intent i) {
        String number = i.getData() == null ? "" : i.getData().getLastPathSegment();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(20, 80, 20, 200);
        TextView name = new TextView(this);
        name.setId(R.id.conversation_contact_name);
        // Numbers ending in 9 open the wrong chat, to see that nothing is pressed there.
        name.setText(number.endsWith("9") ? "Jemand Anders" : "+" + number);
        page.addView(name);
        for (String kind : new String[] {"Videoanruf", "Sprachanruf"}) {
            ImageButton call = new ImageButton(this);
            call.setContentDescription(kind);
            call.setImageResource(android.R.drawable.ic_menu_call);
            call.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage(kind + " starten?")
                .setNegativeButton("Abbrechen", null).setPositiveButton("Anrufen", (d, w) -> done(kind + " " + number)).show());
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
        entry.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            public void onTextChanged(CharSequence s, int a, int c, int d) { }
            public void afterTextChanged(Editable s) { send.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE); }
        });
        setContentView(page);
    }

    private void done(String what) {
        Log.i("FakeWhatsApp", what);
        Toast.makeText(this, what, Toast.LENGTH_LONG).show();
    }
}
