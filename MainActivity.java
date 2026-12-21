package com.flask.timer;
import android.app.*;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.webkit.*;
import java.util.*;

public class MainActivity extends Activity {
  SharedPreferences s;
  public void onCreate(Bundle b) {
    super.onCreate(b);
    s = getSharedPreferences("t", 0);
    WebView w = new WebView(this);
    w.getSettings().setJavaScriptEnabled(true);
    w.addJavascriptInterface(this, "App");
    w.loadUrl("file:///android_asset/index.html");
    setContentView(w);
    if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
    if (s.getBoolean("armed", false)) startForegroundService(new Intent(this, FollowService.class));
  }
  boolean usageAllowed() {
    AppOpsManager a = (AppOpsManager) getSystemService(APP_OPS_SERVICE);
    return a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), getPackageName()) == AppOpsManager.MODE_ALLOWED;
  }
  @JavascriptInterface public int total() { return s.getInt("total", 1500); }
  @JavascriptInterface public double elapsed() { return s.getLong("ms", 0) / 1000.0; }
  @JavascriptInterface public boolean armed() { return s.getBoolean("armed", false); }
  @JavascriptInterface public String appName() { return s.getString("name", ""); }
  @JavascriptInterface public void setTotal(int t) { pause(); s.edit().putInt("total", t).putLong("ms", 0).apply(); }
  @JavascriptInterface public void reset() { setTotal(total()); }
  @JavascriptInterface public void pause() {
    s.edit().putBoolean("armed", false).apply();
    stopService(new Intent(this, FollowService.class));
  }
  @JavascriptInterface public void start() { runOnUiThread(() -> {
    if (appName().isEmpty()) { chooseApp(); return; }
    if (!usageAllowed()) { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); return; }
    if (!Settings.canDrawOverlays(this)) { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); return; }
    if (s.getLong("ms", 0) >= total() * 1000L) s.edit().putLong("ms", 0).apply();
    s.edit().putBoolean("armed", true).apply();
    startForegroundService(new Intent(this, FollowService.class));
  }); }
  @JavascriptInterface public void chooseApp() { runOnUiThread(() -> {
    List<ResolveInfo> l = getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
    l.sort(Comparator.comparing(r -> r.loadLabel(getPackageManager()).toString().toLowerCase()));
    String[] names = new String[l.size()];
    for (int i = 0; i < names.length; i++) names[i] = l.get(i).loadLabel(getPackageManager()).toString();
    new AlertDialog.Builder(this).setTitle("Which app do you study in?").setItems(names, (d, i) ->
      s.edit().putString("name", names[i]).putString("pkg", l.get(i).activityInfo.packageName).apply()).show();
  }); }
}
