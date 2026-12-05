package pl.cinekolor;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;

public class MainActivity extends Activity {

    private static final int REQ_PHOTO = 1, REQ_VIDEO = 2, REQ_GALLERY = 3;
    private Uri pendingUri;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) {
            String s = b.getString("pending");
            if (s != null) pendingUri = Uri.parse(s);
        }
        getWindow().setStatusBarColor(0xFF101014);
        getWindow().setNavigationBarColor(0xFF101014);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(0xFF101014);
        int pad = dp(28);
        root.setPadding(pad, dp(70), pad, pad);

        TextView logo = new TextView(this);
        logo.setText("● ● ●");
        logo.setTextSize(26);
        logo.setTextColor(0xFFFF8A3D);
        logo.setGravity(Gravity.CENTER);
        root.addView(logo);

        TextView title = new TextView(this);
        title.setText("CineKolor");
        title.setTextSize(38);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Kinowe kolory w kilka ruchów.\nWybierz styl, przesuń kropkę albo stuknij w kolor na obrazie.");
        sub.setTextSize(15);
        sub.setTextColor(0xFFAAAAAA);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(8), 0, dp(40));
        root.addView(sub);

        root.addView(bigButton("🎥  Nagraj wideo", 0xFFFF8A3D, v -> captureVideo()));
        root.addView(bigButton("📷  Zrób zdjęcie", 0xFF1FB5B0, v -> capturePhoto()));
        root.addView(bigButton("🖼  Otwórz z galerii", 0xFF3A3A44, v -> openGallery()));

        TextView foot = new TextView(this);
        foot.setText("Gotowe zdjęcia i filmy trafiają do galerii, do folderu CineKolor.");
        foot.setTextSize(13);
        foot.setTextColor(0xFF777777);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(30), 0, 0);
        root.addView(foot);

        setContentView(root);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (pendingUri != null) out.putString("pending", pendingUri.toString());
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private Button bigButton(String text, int color, View.OnClickListener l) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(19);
        btn.setTextColor(Color.WHITE);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(18));
        btn.setBackground(bg);
        btn.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(66));
        lp.bottomMargin = dp(14);
        btn.setLayoutParams(lp);
        return btn;
    }

    private Uri newCacheUri(String name) {
        File f = new File(getCacheDir(), name);
        return FileProvider.getUriForFile(this, "pl.cinekolor.files", f);
    }

    private void withOutput(Intent i, Uri out) {
        i.putExtra(MediaStore.EXTRA_OUTPUT, out);
        i.setClipData(ClipData.newRawUri("out", out));
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    private void capturePhoto() {
        pendingUri = newCacheUri("zdjecie_" + System.currentTimeMillis() + ".jpg");
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        withOutput(i, pendingUri);
        start(i, REQ_PHOTO);
    }

    private void captureVideo() {
        pendingUri = newCacheUri("film_" + System.currentTimeMillis() + ".mp4");
        Intent i = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
        withOutput(i, pendingUri);
        start(i, REQ_VIDEO);
    }

    private void openGallery() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"image/*", "video/*"});
        start(i, REQ_GALLERY);
    }

    private void start(Intent i, int req) {
        try {
            startActivityForResult(i, req);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Brak aplikacji, która to obsłuży", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        Uri uri = null;
        boolean video = false;
        if (req == REQ_PHOTO) {
            uri = pendingUri;
        } else if (req == REQ_VIDEO) {
            video = true;
            File f = pendingUri == null ? null : new File(getCacheDir(), pendingUri.getLastPathSegment());
            if (f != null && f.exists() && f.length() > 0) uri = pendingUri;
            else if (data != null && data.getData() != null) uri = data.getData();
        } else if (req == REQ_GALLERY && data != null) {
            uri = data.getData();
            String type = uri == null ? null : getContentResolver().getType(uri);
            video = type != null && type.startsWith("video");
        }
        if (uri == null) {
            Toast.makeText(this, "Nie udało się wczytać pliku", Toast.LENGTH_LONG).show();
            return;
        }
        Intent e = new Intent(this, EditorActivity.class);
        e.setData(uri);
        e.putExtra("video", video);
        e.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(e);
    }
}
