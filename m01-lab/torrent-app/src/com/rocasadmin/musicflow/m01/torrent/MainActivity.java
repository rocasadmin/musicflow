package com.rocasadmin.musicflow.m01.torrent;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class MainActivity extends Activity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding, padding, padding);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(24);
        content.addView(title);

        TextView status = new TextView(this);
        status.setText(R.string.status);
        status.setTextSize(20);
        content.addView(status);

        TextView description = new TextView(this);
        description.setText(R.string.description);
        description.setTextSize(16);
        content.addView(description);

        setContentView(content);
    }
}
