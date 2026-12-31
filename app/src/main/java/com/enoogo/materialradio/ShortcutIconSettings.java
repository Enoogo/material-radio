package com.enoogo.materialradio;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.*;
import android.graphics.drawable.Icon;
import androidx.exifinterface.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.util.AtomicFile;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.*;
import java.util.Collections;

final class ShortcutIconSettings {
    private static final String ID = "desktop_icon", FILE = "desktop_icon_image.png";
    private final SettingsActivity a;
    private final ActivityResultLauncher<String> picker;

    private ShortcutIconSettings(SettingsActivity activity) {
        a = activity;
        picker = a.registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri != null) receive(uri, Prefs.keepIconCopy(a));
        });
    }

    static void install(SettingsActivity a) {
        ShortcutIconSettings helper = new ShortcutIconSettings(a);
        a.findViewById(R.id.shortcut_row).setOnClickListener(v -> helper.choose());
    }

    private void choose() {
        if (Build.VERSION.SDK_INT < 26) {
            toast(a, "Shortcuts require Android 8 or newer");
            return;
        }
        String[] items = {a.getString(R.string.choose_image),
                a.getString(R.string.saved_image)};
        new MaterialAlertDialogBuilder(a).setTitle(R.string.shortcut).setItems(items, (dialog, which) -> {
            if (which == 0) picker.launch("image/*");
            else restoreSaved();
        }).setNegativeButton(R.string.cancel, null).show();
    }

    private void receive(Uri uri, boolean keep) {
        new Thread(() -> {
            try {
                Bitmap image = readImage(uri);
                if (keep) saveImage(image);
                a.runOnUiThread(() -> {
                    if (!a.isDestroyed() && !a.isFinishing()) publish(a, image);
                });
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                a.runOnUiThread(() -> toast(a, "Could not read or save this image"));
            }
        }, "Shortcut image").start();
    }

    private void restoreSaved() {
        Bitmap image = BitmapFactory.decodeFile(a.getFileStreamPath(FILE).getAbsolutePath());
        if (image == null) {
            toast(a, "No saved image");
        } else {
            publish(a, image);
        }
    }

    private void saveImage(Bitmap bitmap) throws IOException {
        AtomicFile file = new AtomicFile(a.getFileStreamPath(FILE));
        FileOutputStream out = file.startWrite();
        try {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("PNG");
            file.finishWrite(out);
        } catch (IOException | RuntimeException ex) {
            file.failWrite(out);
            throw ex;
        }
    }

    private Bitmap readImage(Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = a.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, options); }
        if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("Invalid image");
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 2048) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        Bitmap source;
        try (InputStream in = a.getContentResolver().openInputStream(uri)) { source = BitmapFactory.decodeStream(in, null, options); }
        if (source == null) throw new IOException("Invalid image");
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try (InputStream in = a.getContentResolver().openInputStream(uri)) {
            if (in != null) orientation = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (IOException ignored) { }
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.setScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_180: matrix.setRotate(180); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.setScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: matrix.setRotate(90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_90: matrix.setRotate(90); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: matrix.setRotate(-90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_270: matrix.setRotate(-90); break;
            default: break;
        }
        Bitmap oriented = Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
        int side = Math.min(oriented.getWidth(), oriented.getHeight());
        int x = (oriented.getWidth() - side) / 2, y = (oriented.getHeight() - side) / 2;
        Bitmap result = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        canvas.drawColor(Color.WHITE);
        canvas.drawBitmap(oriented, new Rect(x, y, x + side, y + side), new Rect(0, 0, 432, 432), new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        if (oriented != source) oriented.recycle();
        source.recycle();
        return result;
    }

    private static boolean publish(Context c, Bitmap bitmap) {
        if (Build.VERSION.SDK_INT < 26) {
            toast(c, "Desktop shortcuts require Android 8 or newer");
            return false;
        }
        try {
            ShortcutManager manager = c.getSystemService(ShortcutManager.class);
            if (manager == null) throw new IllegalStateException();
            ShortcutInfo info = shortcut(c, bitmap);
            boolean pinned = false;
            for (ShortcutInfo existing : manager.getPinnedShortcuts()) if (ID.equals(existing.getId())) pinned = true;
            if (pinned) {
                if (!manager.updateShortcuts(Collections.singletonList(info))) throw new IllegalStateException();
                toast(c, "Shortcut updated");
            } else {
                if (!manager.isRequestPinShortcutSupported() || !manager.requestPinShortcut(info, null)) throw new IllegalStateException();
                toast(c, "Confirm the shortcut in your launcher");
            }
            return true;
        } catch (RuntimeException e) {
            toast(c, "The launcher could not create or update this shortcut");
            return false;
        }
    }

    @androidx.annotation.RequiresApi(26)
    private static ShortcutInfo shortcut(Context c, Bitmap bitmap) {
        Intent intent = new Intent(c, MainActivity.class).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return new ShortcutInfo.Builder(c, ID).setShortLabel(c.getString(R.string.app_name)).setIntent(intent).setIcon(Icon.createWithAdaptiveBitmap(bitmap)).build();
    }

    private static void toast(Context c, String message) { Toast.makeText(c, message, Toast.LENGTH_LONG).show(); }
}
