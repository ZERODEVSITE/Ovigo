package com.ovigo.video;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;

public class MainActivity extends Activity {
    private static final int PICK = 1;
    private Uri audioUri, videoUri;
    private Typeface bold, black;
    private Button pick, make, play, share;
    private EditText name;
    private ProgressBar bar;
    private TextView status;
    private ImageView preview;
    private boolean busy;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        bold = Typeface.createFromAsset(getAssets(), "cairo_bold.ttf");
        black = Typeface.createFromAsset(getAssets(), "cairo_black.ttf");

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(24), dp(24), dp(24), dp(24));

        ImageView logo = new ImageView(this);
        try (InputStream in = getAssets().open("logo.jpg")) {
            Bitmap full = BitmapFactory.decodeStream(in);
            float k = full.getWidth() / 1024f;
            logo.setImageBitmap(Bitmap.createBitmap(full, (int) (80 * k), (int) (345 * k),
                    (int) (865 * k), (int) (335 * k)));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        box.addView(logo, new LinearLayout.LayoutParams(-1, dp(100)));

        pick = button("اختار ملف الصوت", false);
        name = new EditText(this);
        name.setHint("اكتب الاسم");
        name.setSingleLine(true);
        name.setGravity(Gravity.CENTER);
        name.setTypeface(bold);
        name.setTextSize(22);
        name.setTextColor(Color.WHITE);
        name.setHintTextColor(0xFF8A8494);
        make = button("اعمل الفيديو", true);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        status = new TextView(this);
        status.setTypeface(bold);
        status.setTextColor(Color.WHITE);
        status.setGravity(Gravity.CENTER);
        preview = new ImageView(this);
        play = button("شغّل الفيديو", false);
        share = button("مشاركة", false);

        add(box, pick);
        add(box, name);
        add(box, make);
        add(box, bar);
        add(box, status);
        box.addView(preview, new LinearLayout.LayoutParams(-1, dp(360)));
        add(box, play);
        add(box, share);
        bar.setVisibility(View.GONE);
        play.setVisibility(View.GONE);
        share.setVisibility(View.GONE);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.setFitsSystemWindows(true);
        scroll.addView(box);
        setContentView(scroll);

        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("audio/*");
            startActivityForResult(i, PICK);
        });
        make.setOnClickListener(v -> start());
        play.setOnClickListener(v -> open(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(videoUri, "video/mp4")));
        share.setOnClickListener(v -> open(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                .setType("video/mp4").putExtra(Intent.EXTRA_STREAM, videoUri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "مشاركة")));
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private Button button(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setTypeface(black);
        b.setTextColor(Color.WHITE);
        b.setTextSize(17);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                primary ? new int[]{Design.PURPLE, Design.CYAN} : new int[]{0xFF251C30, 0xFF251C30});
        d.setCornerRadius(dp(16));
        b.setBackground(d);
        return b;
    }

    private void add(LinearLayout box, View v) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(14);
        box.addView(v, p);
    }

    private void open(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Exception e) {
            status.setText("مفيش تطبيق يفتح الفيديو");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK && result == RESULT_OK && data != null) {
            audioUri = data.getData();
            pick.setText("تم اختيار الصوت ✓");
        }
    }

    private void start() {
        String title = name.getText().toString().trim();
        if (busy) return;
        if (audioUri == null || title.isEmpty()) {
            status.setText("اختار الصوت واكتب الاسم الأول");
            return;
        }
        busy(true);
        status.setText("بقرا الصوت…");
        Uri source = audioUri;
        new Thread(() -> {
            File temp = new File(getCacheDir(), "out.mp4");
            try {
                Audio audio = Audio.load(this, source);
                Design design = new Design(getAssets(), title, audio);
                Video.export(design, audio, temp, (percent, shot) -> runOnUiThread(() -> {
                    bar.setProgress(percent);
                    status.setText("بعمل الفيديو " + percent + "%");
                    preview.setImageBitmap(shot);
                }));
                Uri saved = save(temp, title);
                runOnUiThread(() -> {
                    videoUri = saved;
                    busy(false);
                    status.setText("الفيديو اتحفظ في Movies/Ovigo ✓");
                    play.setVisibility(View.VISIBLE);
                    share.setVisibility(View.VISIBLE);
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    busy(false);
                    status.setText("حصلت مشكلة: " + e.getMessage());
                });
            } finally {
                temp.delete();
            }
        }).start();
    }

    private void busy(boolean on) {
        busy = on;
        pick.setEnabled(!on);
        make.setEnabled(!on);
        name.setEnabled(!on);
        bar.setProgress(0);
        bar.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            play.setVisibility(View.GONE);
            share.setVisibility(View.GONE);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private Uri save(File file, String title) throws IOException {
        ContentResolver r = getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, "Ovigo_"
                + title.replaceAll("[\\\\/:*?\"<>|]", "_") + "_" + System.currentTimeMillis() + ".mp4");
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Ovigo");
        v.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new IOException("معرفتش أحفظ الفيديو");
        try (InputStream in = new FileInputStream(file); OutputStream out = r.openOutputStream(uri)) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        } catch (IOException e) {
            r.delete(uri, null, null);
            throw e;
        }
        v.clear();
        v.put(MediaStore.Video.Media.IS_PENDING, 0);
        r.update(uri, v, null, null);
        return uri;
    }
}
