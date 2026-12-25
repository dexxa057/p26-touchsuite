package com.zinwa.p26touch;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Public stable channel. No URL, filename or installer argument comes from an incoming intent. */
final class UpdateRelease {
    private static final String REPO = "dexxa057/p26-touchsuite";
    private static final String LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final String APK = "P26TouchSuite.apk";
    private static final long MAX_SIZE = 256L * 1024 * 1024;
    private static final int MAX_JSON = 512 * 1024;
    private static final String VERSION = "(0|[1-9][0-9]{0,8})";
    private static final String SEMVER = VERSION + "[.]" + VERSION + "[.]" + VERSION;

    final String version;
    final long bytes;
    final String sha256;

    private UpdateRelease(String version, long bytes, String sha256) {
        this.version = version;
        this.bytes = bytes;
        this.sha256 = sha256;
    }

    private static String assetUrl(String version) {
        return "https://github.com/" + REPO + "/releases/download/v" + version + "/" + APK;
    }

    static boolean newer(String candidate, String installed) {
        if (candidate == null || installed == null || !candidate.matches(SEMVER) || !installed.matches(SEMVER)) {
            return false;
        }
        String[] a = candidate.split("[.]"), b = installed.split("[.]");
        for (int i = 0; i < 3; i++) {
            int diff = Integer.parseInt(a[i]) - Integer.parseInt(b[i]);
            if (diff != 0) return diff > 0;
        }
        return false;
    }

    static UpdateRelease parse(String json, String installed) throws JSONException, IOException {
        JSONObject release = new JSONObject(json);
        String tag = release.getString("tag_name");
        if (release.getBoolean("draft") || release.getBoolean("prerelease")) return null;
        if (!tag.matches("v" + SEMVER)) throw new IOException("Unexpected release tag");
        String version = tag.substring(1);
        if (!newer(version, installed)) return null;
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (!APK.equals(asset.getString("name"))) continue;
            long bytes = asset.getLong("size");
            String digest = asset.getString("digest");
            if (bytes <= 0 || bytes > MAX_SIZE || !"uploaded".equals(asset.getString("state"))
                    || !assetUrl(version).equals(asset.getString("browser_download_url"))
                    || !digest.matches("sha256:[0-9a-f]{64}")) break;
            return new UpdateRelease(version, bytes, digest.substring(7));
        }
        throw new IOException("Missing or incomplete release APK");
    }

    static boolean trusted(URL url) {
        String host = url.getHost();
        return "https".equals(url.getProtocol()) && url.getUserInfo() == null
                && (url.getPort() == -1 || url.getPort() == 443)
                && ("github.com".equals(host) || "api.github.com".equals(host)
                    || "release-assets.githubusercontent.com".equals(host)
                    || "objects.githubusercontent.com".equals(host));
    }

    private static HttpsURLConnection connect(String address) throws IOException {
        URL url = new URL(address);
        for (int i = 0; i <= 4 && trusted(url); i++) {
            HttpsURLConnection c = (HttpsURLConnection) url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", "P26TouchSuite-Updater");
            c.setRequestProperty("Accept-Encoding", "identity");
            try {
                int status = c.getResponseCode();
                if (status == 200) return c;
                String location = c.getHeaderField("Location");
                if (status < 300 || status >= 400 || location == null) throw new IOException("HTTP " + status);
                url = new URL(url, location);
            } catch (IOException | RuntimeException e) {
                c.disconnect();
                throw e;
            }
            c.disconnect();
        }
        throw new IOException("Unexpected redirect");
    }

    static UpdateRelease latest(String installed) throws IOException, JSONException {
        HttpsURLConnection c = connect(LATEST);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (out.size() + n > MAX_JSON) throw new IOException("Metadata too large");
                out.write(buf, 0, n);
            }
            return parse(new String(out.toByteArray(), StandardCharsets.UTF_8), installed);
        } finally {
            c.disconnect();
        }
    }

    static File directory(Context context) {
        return new File(context.getCacheDir(), "updates");
    }

    File file(Context context) {
        return new File(directory(context), sha256 + ".apk");
    }

    // Only keep the selected release. A successful app replacement invalidates the old download.
    static void clean(Context context, UpdateRelease keep) {
        File[] files = directory(context).listFiles();
        if (files == null) return;
        for (File f : files) {
            if (keep == null || !f.equals(keep.file(context))) f.delete();
        }
    }

    static PackageInfo installed(Context context) throws PackageManager.NameNotFoundException {
        return context.getPackageManager().getPackageInfo(context.getPackageName(),
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES));
    }

    boolean matches(PackageInfo current, PackageInfo archive) {
        if (archive == null || !current.packageName.equals(archive.packageName)
                || !version.equals(archive.versionName) || !newer(version, current.versionName)
                || archive.getLongVersionCode() <= current.getLongVersionCode()
                || current.signingInfo == null || archive.signingInfo == null) return false;
        Signature[] a = current.signingInfo.getApkContentsSigners();
        Signature[] b = archive.signingInfo.getApkContentsSigners();
        return a != null && b != null && a.length == 1 && b.length == 1 && a[0].equals(b[0]);
    }

    private void copy(InputStream in, FileOutputStream out, AtomicBoolean cancel, IntConsumer progress)
            throws Exception {
        byte[] buffer = new byte[65536];
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        long count = 0;
        int n, last = -1;
        while ((n = in.read(buffer)) != -1) {
            if (cancel.get()) throw new InterruptedIOException();
            count += n;
            if (count > bytes) throw new SecurityException("Oversized APK");
            hash.update(buffer, 0, n);
            if (out != null) out.write(buffer, 0, n);
            int pct = (int) (count * 100 / bytes);
            if (pct != last) progress.accept(last = pct);
        }
        if (count != bytes) throw new IOException("Incomplete APK");
        StringBuilder actual = new StringBuilder(64);
        for (byte b : hash.digest()) {
            actual.append(Character.forDigit((b & 255) >>> 4, 16)).append(Character.forDigit(b & 15, 16));
        }
        if (!sha256.contentEquals(actual)) throw new SecurityException("Wrong APK digest");
    }

    void download(Context context, AtomicBoolean cancel, IntConsumer progress) throws Exception {
        File dir = directory(context);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Update cache unavailable");
        File apk = file(context);
        File tmp = new File(dir, "pending.apk");
        boolean cached = apk.isFile();
        boolean valid = false;
        try {
            if (cached) {
                try (FileInputStream in = new FileInputStream(apk)) {
                    copy(in, null, cancel, progress);
                }
            } else {
                HttpsURLConnection c = connect(assetUrl(version));
                try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                    copy(in, out, cancel, progress);
                } finally {
                    c.disconnect();
                }
            }
            if (cancel.get()) throw new InterruptedIOException();
            PackageInfo archive = context.getPackageManager().getPackageArchiveInfo(
                    (cached ? apk : tmp).getAbsolutePath(),
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES));
            if (!matches(installed(context), archive)) throw new SecurityException("Incompatible APK");
            if (!cached && !tmp.renameTo(apk)) throw new IOException("Cannot store APK");
            valid = true;
        } finally {
            tmp.delete();
            if (!valid && cached) apk.delete();
        }
    }
}
