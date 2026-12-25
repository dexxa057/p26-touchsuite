package com.zinwa.p26touch;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/** Runs in a test-only package with no network or installation permissions. */
public final class UpdateTests extends Instrumentation {
    private int checks;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            runChecks();
            result.putString("stream", "PASS " + checks + " updater checks");
            finish(-1, result);
        } catch (Throwable t) {
            result.putString("stream", android.util.Log.getStackTraceString(t));
            finish(0, result);
        }
    }

    private void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
    }

    private void runChecks() throws Exception {
        check(UpdateRelease.newer("3.7.10", "3.7.9"), "numeric order");
        check(UpdateRelease.newer("4.0.0", "3.99.99"), "major");
        for (String tag : new String[]{"3.7.3", "3.6.10", "3.8.0-rc1", "3.7", "99999999999.0.0", "../4.0.0"}) {
            check(!UpdateRelease.newer(tag, "3.7.3"), tag);
        }
        check(UpdateRelease.trusted(new URL("https://release-assets.githubusercontent.com/download")), "asset host");
        for (String url : new String[]{"http://github.com/x", "https://github.com.invalid/",
                "https://github.com:123/", "https://example.com@github.com/"}) {
            check(!UpdateRelease.trusted(new URL(url)), url);
        }
        JSONObject asset = new JSONObject().put("name","P26TouchSuite.apk").put("state","uploaded")
                .put("browser_download_url","https://github.com/dexxa057/p26-touchsuite/releases/download/v3.7.4/P26TouchSuite.apk")
                .put("size",100L).put("digest","sha256:" + "0".repeat(64));
        JSONObject data = new JSONObject().put("tag_name","v3.7.4").put("draft",false)
                .put("prerelease",false).put("assets",new JSONArray().put(asset));
        check(UpdateRelease.parse(data.toString(),"3.7.4") == null, "same release");
        for (String field : new String[]{"draft","prerelease"}) {
            check(UpdateRelease.parse(data.put(field,true).toString(),"3.7.3") == null, field);
            data.put(field,false);
        }
        for (String field : new String[]{"name","state","browser_download_url","digest","size"}) {
            Object value = asset.get(field);
            asset.put(field,field.equals("size") ? -1 : "bad");
            try {
                UpdateRelease.parse(data.toString(),"3.7.3");
                throw new AssertionError("accepted " + field);
            } catch (IOException expected) {
                checks++;
            }
            asset.put(field,value);
        }
        Context app = getTargetContext();
        for (String variant : new String[]{"good","signer","package","code","name","digest","truncated","cancel"}) {
            byte[] apk;
            boolean alter = variant.equals("digest") || variant.equals("truncated") || variant.equals("cancel");
            try (InputStream in = app.getAssets().open((alter ? "good" : variant) + ".apk")) {
                apk = in.readAllBytes();
            }
            StringBuilder digest = new StringBuilder("sha256:");
            for (byte b : MessageDigest.getInstance("SHA-256").digest(apk)) digest.append(String.format("%02x", b));
            asset.put("size",apk.length).put("digest",digest.toString());
            UpdateRelease release = UpdateRelease.parse(data.toString(),"3.7.3");
            File cached = release.file(app);
            cached.getParentFile().mkdirs();
            if (variant.equals("digest")) apk[0] ^= 1;
            if (variant.equals("truncated")) apk = java.util.Arrays.copyOf(apk, apk.length - 1);
            Files.write(cached.toPath(),apk);
            try {
                release.download(app,new AtomicBoolean(variant.equals("cancel")), ignored -> {});
                check(variant.equals("good") && cached.isFile(), "unexpected success " + variant);
            } catch (IOException | SecurityException e) {
                check(!variant.equals("good") && !cached.exists(), "unexpected result " + variant);
            }
            UpdateRelease.clean(app,null);
        }
    }
}
