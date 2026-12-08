package com.myschedule.calendar;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class CalWidget extends AppWidgetProvider {

    static final String ACTION_REFRESH = "com.myschedule.calendar.REFRESH";
    static final String PREFS = "cal";
    static final String PREF_EVENTS = "events";

    private static final int RED = 0xFFE5383B;
    private static final int BLUE = 0xFF2F7DE1;
    private static final int INK = 0xFF1F2430;
    private static final int GRAY = 0xFF7B8394;
    // 영어 요일 대신 한글을 쓰려면 아래 배열을 {"일","월","화","수","목","금","토"} 로 바꾸세요.
    private static final String[] WD = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) render(c, m, id);
        schedule(c);
    }

    @Override
    public void onEnabled(Context c) {
        schedule(c);
    }

    @Override
    public void onDisabled(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(refreshIntent(c));
    }

    @Override
    public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction();
        if (ACTION_REFRESH.equals(a) || Intent.ACTION_DATE_CHANGED.equals(a)
                || Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
            updateAll(c);
            schedule(c);
        }
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, CalWidget.class));
        for (int id : ids) render(c, m, id);
    }

    private static PendingIntent refreshIntent(Context c) {
        Intent i = new Intent(c, CalWidget.class).setAction(ACTION_REFRESH);
        return PendingIntent.getBroadcast(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** 다음 자정 직후에 위젯을 갱신하도록 알람 예약 */
    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Calendar n = Calendar.getInstance();
        n.add(Calendar.DAY_OF_MONTH, 1);
        n.set(Calendar.HOUR_OF_DAY, 0);
        n.set(Calendar.MINUTE, 0);
        n.set(Calendar.SECOND, 5);
        n.set(Calendar.MILLISECOND, 0);
        am.set(AlarmManager.RTC, n.getTimeInMillis(), refreshIntent(c));
    }

    private static int rid(Context c, String name) {
        return c.getResources().getIdentifier(name, "id", c.getPackageName());
    }

    /** 일요일·공휴일은 빨강, 토요일은 파랑 */
    private static int dayColor(int dow, boolean holiday) {
        if (holiday || dow == 0) return RED;
        if (dow == 6) return BLUE;
        return INK;
    }

    static void render(Context c, AppWidgetManager m, int id) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        Calendar now = Calendar.getInstance();
        int y = now.get(Calendar.YEAR), mo = now.get(Calendar.MONTH), d = now.get(Calendar.DAY_OF_MONTH);
        int dow = now.get(Calendar.DAY_OF_WEEK) - 1;
        Map<Integer, String> hol = Holidays.forYear(y);
        String holName = hol.get(Holidays.key(y, mo + 1, d));
        int col = dayColor(dow, holName != null);

        // 왼쪽 상단: 요일 · 연.월.일
        v.setTextViewText(R.id.wd, WD[dow]);
        v.setTextColor(R.id.wd, col);
        v.setTextViewText(R.id.date, String.format(Locale.US, "%02d.%02d.%02d", y % 100, mo + 1, d));
        v.setTextColor(R.id.date, col);

        // 왼쪽 하단: 이번 달 달력
        Calendar first = new GregorianCalendar(y, mo, 1);
        int off = first.get(Calendar.DAY_OF_WEEK) - 1;
        int dim = first.getActualMaximum(Calendar.DAY_OF_MONTH);
        int rows = (off + dim + 6) / 7;
        for (int r = 0; r < 6; r++) {
            v.setViewVisibility(rid(c, "row" + r), r < rows ? View.VISIBLE : View.GONE);
            for (int k = 0; k < 7; k++) {
                int cid = rid(c, "c" + r + k);
                int day = r * 7 + k - off + 1;
                if (day < 1 || day > dim) {
                    v.setTextViewText(cid, "");
                    v.setInt(cid, "setBackgroundResource", 0);
                    continue;
                }
                v.setTextViewText(cid, String.valueOf(day));
                if (day == d) {
                    v.setTextColor(cid, Color.WHITE);
                    v.setInt(cid, "setBackgroundResource", R.drawable.today_bg);
                } else {
                    boolean isHol = hol.containsKey(Holidays.key(y, mo + 1, day));
                    v.setTextColor(cid, dayColor(k, isHol));
                    v.setInt(cid, "setBackgroundResource", 0);
                }
            }
        }

        // 오른쪽 하단: 오늘의 일정
        v.setTextViewText(R.id.sched, scheduleText(c, holName, y, mo + 1, d));

        // 위젯을 누르면 일정 앱 실행
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        int[] targets = {R.id.root, R.id.topLeft, R.id.topRight, R.id.calBlock, R.id.sched};
        for (int t : targets) v.setOnClickPendingIntent(t, pi);

        m.updateAppWidget(id, v);
    }

    private static CharSequence scheduleText(Context c, String holName, int y, int mo, int d) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (holName != null) {
            int s = sb.length();
            sb.append(holName).append("\n");
            sb.setSpan(new ForegroundColorSpan(RED), s, s + holName.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        List<JSONObject> list = todayEvents(c, String.format(Locale.US, "%04d-%02d-%02d", y, mo, d));
        if (list.isEmpty()) {
            sb.append("일정이 없습니다\n좋은 하루 보내세요!");
            return sb;
        }
        int max = 6;
        for (int i = 0; i < list.size() && i < max; i++) {
            JSONObject e = list.get(i);
            boolean done = e.optBoolean("d");
            int s = sb.length();
            sb.append(done ? "✓ " : "• ").append(e.optString("t"));
            if (done) {
                sb.setSpan(new StrikethroughSpan(), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(GRAY), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (i < list.size() - 1 && i < max - 1) sb.append("\n");
        }
        if (list.size() > max) sb.append("\n외 ").append(String.valueOf(list.size() - max)).append("건");
        return sb;
    }

    private static List<JSONObject> todayEvents(Context c, String today) {
        List<JSONObject> out = new ArrayList<>();
        try {
            String json = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_EVENTS, "[]");
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject e = a.optJSONObject(i);
                if (e == null) continue;
                String s = e.optString("s"), en = e.optString("e");
                if (en.isEmpty()) en = s;
                if (!s.isEmpty() && s.compareTo(today) <= 0 && today.compareTo(en) <= 0) out.add(e);
            }
        } catch (Exception ignored) {
        }
        Collections.sort(out, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) {
                int da = a.optBoolean("d") ? 1 : 0, db = b.optBoolean("d") ? 1 : 0;
                if (da != db) return da - db;
                return a.optString("s").compareTo(b.optString("s"));
            }
        });
        return out;
    }
}
