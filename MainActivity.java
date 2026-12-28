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
    w.getSettings().setDomStorageEnabled(true);
    w.getSettings().setMediaPlaybackRequiresUserGesture(false);
    w.addJavascriptInterface(this, "App");
    w.loadUrl("file:///android_asset/index.html");
    setContentView(w);
    if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
    if (armed() || watching()) startForegroundService(new Intent(this, FollowService.class));
  }
  boolean usageAllowed() {
    AppOpsManager a = (AppOpsManager) getSystemService(APP_OPS_SERVICE);
    return a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), getPackageName()) == AppOpsManager.MODE_ALLOWED;
  }
  @JavascriptInterface public int total() { return s.getInt("total", 1500); }
  @JavascriptInterface public double elapsed() { return s.getLong("ms", 0) / 1000.0; }
  @JavascriptInterface public boolean armed() { return s.getBoolean("armed", false); }
  @JavascriptInterface public boolean watching() { return s.getBoolean("watch", false); }
  @JavascriptInterface public int watchMin() { return s.getInt("wmin", 15); }
  @JavascriptInterface public int distractCount() { return s.getStringSet("dpk", new HashSet<String>()).size(); }
  @JavascriptInterface public String appName() { return s.getString("name", ""); }
  @JavascriptInterface public void setTotal(int t) { pause(); s.edit().putInt("total", t).putLong("ms", 0).putInt("hrs", 0).apply(); }
  @JavascriptInterface public void reset() { setTotal(total()); }
  String day() { return new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(System.currentTimeMillis() - 3 * 3600000L)); }
  @JavascriptInterface public long activeMs() {
    long t = 0;
    for (Map.Entry<String, ?> e : s.getAll().entrySet()) if (e.getKey().startsWith("d_")) t += (Long) e.getValue();
    return t;
  }
  @JavascriptInterface public void checkReset() {
    String d = day(), prev = s.getString("sd", "");
    if (d.equals(prev)) return;
    SharedPreferences.Editor ed = s.edit().putString("sd", d);
    if (!prev.isEmpty()) ed.putBoolean("armed", false).putLong("ms", 0).putInt("hrs", 0).putLong("run", 0);
    ed.apply();
    if (!prev.isEmpty() && !watching()) stopService(new Intent(this, FollowService.class));
  }
  @JavascriptInterface public String fishState() {
    if (!armed()) FollowService.fish(s, false);
    int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
    return s.getFloat("fh", 100f) + "," + s.getInt("fd", 0) + "," + ((hr >= 9 && hr < 13) ? 1 : 0);
  }
  @JavascriptInterface public int runSec() { return (int) (s.getLong("run", 0) / 1000); }
  @JavascriptInterface public String log() {
    try {
      org.json.JSONObject o = new org.json.JSONObject();
      for (Map.Entry<String, ?> e : s.getAll().entrySet()) {
        String k = e.getKey();
        if (k.startsWith("d_") || k.startsWith("p_") || k.startsWith("h_")) {
          String d = k.substring(2);
          org.json.JSONObject j = o.optJSONObject(d);
          if (j == null) { j = new org.json.JSONObject(); o.put(d, j); }
          if (k.charAt(0) == 'd') j.put("s", ((Long) e.getValue()) / 1000);
          else if (k.charAt(0) == 'p') j.put("p", ((Integer) e.getValue()).intValue());
          else j.put("h", 1);
        }
      }
      return o.toString();
    } catch (Exception x) { return "{}"; }
  }
  @JavascriptInterface public void pause() {
    if (armed()) s.edit().putInt("p_" + day(), s.getInt("p_" + day(), 0) + 1).apply();
    s.edit().putBoolean("armed", false).apply();
    if (!watching()) stopService(new Intent(this, FollowService.class));
  }
  @JavascriptInterface public void start() { runOnUiThread(() -> {
    if (appName().isEmpty()) { chooseApp(); return; }
    if (!usageAllowed()) { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); return; }
    if (s.getLong("ms", 0) >= total() * 1000L) s.edit().putLong("ms", 0).putInt("hrs", 0).apply();
    s.edit().putBoolean("armed", true).apply();
    startForegroundService(new Intent(this, FollowService.class));
  }); }
  List<ResolveInfo> apps() {
    List<ResolveInfo> l = getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
    l.sort(Comparator.comparing(r -> r.loadLabel(getPackageManager()).toString().toLowerCase()));
    return l;
  }
  @JavascriptInterface public void chooseApp() { runOnUiThread(() -> {
    List<ResolveInfo> l = apps();
    String[] names = new String[l.size()];
    for (int i = 0; i < names.length; i++) names[i] = l.get(i).loadLabel(getPackageManager()).toString();
    new AlertDialog.Builder(this).setTitle("Which app do you study in?").setItems(names, (d, i) ->
      s.edit().putString("name", names[i]).putString("pkg", l.get(i).activityInfo.packageName).apply()).show();
  }); }
  @JavascriptInterface public void chooseDistract() { runOnUiThread(() -> {
    List<ResolveInfo> l = apps();
    Set<String> cur = new HashSet<String>(s.getStringSet("dpk", new HashSet<String>()));
    String[] names = new String[l.size()], pk = new String[l.size()];
    boolean[] chk = new boolean[l.size()];
    for (int i = 0; i < names.length; i++) {
      names[i] = l.get(i).loadLabel(getPackageManager()).toString();
      pk[i] = l.get(i).activityInfo.packageName;
      chk[i] = cur.contains(pk[i]);
    }
    new AlertDialog.Builder(this).setTitle("Which apps distract you?")
      .setMultiChoiceItems(names, chk, (d, i, c) -> { if (c) cur.add(pk[i]); else cur.remove(pk[i]); })
      .setPositiveButton("Save", (d, i) -> s.edit().putStringSet("dpk", cur).apply()).show();
  }); }
  @JavascriptInterface public void setWatch(boolean on, int min) { runOnUiThread(() -> {
    if (!on) {
      s.edit().putBoolean("watch", false).apply();
      if (!armed()) stopService(new Intent(this, FollowService.class));
      return;
    }
    if (min < 1 || distractCount() == 0) { android.widget.Toast.makeText(this, "Choose apps and a number of minutes first", android.widget.Toast.LENGTH_LONG).show(); return; }
    if (!usageAllowed()) { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); return; }
    s.edit().putBoolean("watch", true).putInt("wmin", min).apply();
    startForegroundService(new Intent(this, FollowService.class));
  }); }
}
