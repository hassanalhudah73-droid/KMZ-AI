package com.kmzai.studio;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import android.graphics.Color;

public class MainActivity extends Activity {
    private static final int PICK_VIDEO = 10;
    private TextView selected;
    private Spinner languages;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(32, 48, 32, 32);
        page.setBackgroundColor(Color.rgb(16,24,39));
        page.setGravity(Gravity.TOP);
        TextView logo = new TextView(this);
        logo.setText("KMZ AI"); logo.setTextSize(34); logo.setTextColor(Color.rgb(108,230,205)); logo.setGravity(Gravity.CENTER);
        page.addView(logo);
        TextView tagline = new TextView(this);
        tagline.setText("Every Movie. Every Language."); tagline.setTextSize(16); tagline.setTextColor(Color.WHITE); tagline.setGravity(Gravity.CENTER);
        page.addView(tagline);
        TextView heading = new TextView(this);
        heading.setText("AI Movie Translator"); heading.setTextSize(23); heading.setTextColor(Color.WHITE); heading.setPadding(0,48,0,12);
        page.addView(heading);
        TextView notice = new TextView(this);
        notice.setText("First prototype. AI dubbing and translation are not connected yet."); notice.setTextSize(14); notice.setTextColor(Color.rgb(255,220,140));
        page.addView(notice);
        Button choose = new Button(this); choose.setText("Choose video"); page.addView(choose);
        selected = new TextView(this); selected.setText("No video selected"); selected.setTextColor(Color.WHITE); selected.setPadding(0,16,0,16); page.addView(selected);
        TextView label = new TextView(this); label.setText("Translate into:"); label.setTextColor(Color.WHITE); label.setTextSize(16); page.addView(label);
        languages = new Spinner(this);
        String[] items = {"Hausa", "Arabic", "French", "Yoruba", "Igbo", "English", "Spanish", "Swahili"};
        languages.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, items)); page.addView(languages);
        Button start = new Button(this); start.setText("Prepare video"); page.addView(start);
        TextView result = new TextView(this); result.setTextColor(Color.WHITE); result.setPadding(0,20,0,0); page.addView(result);
        choose.setOnClickListener(v -> { Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("video/*"); i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i, PICK_VIDEO); });
        start.setOnClickListener(v -> { if (selected.getText().toString().equals("No video selected")) result.setText("Please choose a video first."); else result.setText("Video selected. Target language: " + languages.getSelectedItem() + ". AI translation will be added in a future version."); });
        setContentView(page);
    }
    @Override protected void onActivityResult(int request, int result, Intent data) { super.onActivityResult(request,result,data); if(request==PICK_VIDEO && result==RESULT_OK && data!=null && data.getData()!=null) { Uri uri=data.getData(); selected.setText("Video selected: " + uri.getLastPathSegment()); } }
}
