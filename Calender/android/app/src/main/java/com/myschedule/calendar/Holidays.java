package com.myschedule.calendar;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** 한국 공휴일 계산 (양력 고정 공휴일 + 음력 공휴일 + 대체공휴일 + 임시공휴일). */
final class Holidays {

    /**
     * 정부가 임시로 지정하는 공휴일·선거일은 계산할 수 없으므로 여기에 직접 추가하세요.
     * 형식: {날짜(yyyyMMdd), 이름}
     */
    private static final Object[][] EXTRA = {
            {20250127, "임시공휴일"},
            {20250603, "대통령선거"},
            {20260603, "지방선거"},
            {20280412, "국회의원선거"},
    };

    private static final Map<Integer, Map<Integer, String>> CACHE = new HashMap<>();

    private static final class G {
        final String name;
        final boolean sub;
        final int[] dates;

        G(String name, boolean sub, int... dates) {
            this.name = name;
            this.sub = sub;
            this.dates = dates;
        }
    }

    static int key(int y, int m, int d) {
        return y * 10000 + m * 100 + d;
    }

    private static Calendar cal(int k) {
        return new GregorianCalendar(k / 10000, (k / 100) % 100 - 1, k % 100);
    }

    private static int plus(int k, int n) {
        Calendar c = cal(k);
        c.add(Calendar.DAY_OF_MONTH, n);
        return key(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    private static int dow(int k) {
        return cal(k).get(Calendar.DAY_OF_WEEK);
    }

    /** 해당 연도의 공휴일: yyyyMMdd -> 이름 */
    static synchronized Map<Integer, String> forYear(int y) {
        Map<Integer, String> cached = CACHE.get(y);
        if (cached != null) return cached;

        int[] lunar = lunarDays(y); // 설날, 부처님오신날, 추석 (양력 yyyyMMdd, 없으면 -1)
        List<G> gs = new ArrayList<>();
        gs.add(new G("신정", false, key(y, 1, 1)));
        gs.add(new G("삼일절", true, key(y, 3, 1)));
        gs.add(new G("어린이날", true, key(y, 5, 5)));
        gs.add(new G("현충일", false, key(y, 6, 6)));
        gs.add(new G("광복절", true, key(y, 8, 15)));
        gs.add(new G("개천절", true, key(y, 10, 3)));
        gs.add(new G("한글날", true, key(y, 10, 9)));
        gs.add(new G("성탄절", true, key(y, 12, 25)));
        if (lunar[0] > 0) gs.add(new G("설날", true, plus(lunar[0], -1), lunar[0], plus(lunar[0], 1)));
        if (lunar[1] > 0) gs.add(new G("부처님오신날", true, lunar[1]));
        if (lunar[2] > 0) gs.add(new G("추석", true, plus(lunar[2], -1), lunar[2], plus(lunar[2], 1)));

        Collections.sort(gs, new Comparator<G>() {
            @Override
            public int compare(G a, G b) {
                return Integer.compare(a.dates[0], b.dates[0]);
            }
        });

        TreeMap<Integer, String> h = new TreeMap<>();
        Map<Integer, Integer> cnt = new HashMap<>();
        for (G g : gs) {
            for (int d : g.dates) {
                Integer n = cnt.get(d);
                cnt.put(d, n == null ? 1 : n + 1);
                if (!h.containsKey(d)) h.put(d, g.name);
            }
        }
        for (Object[] e : EXTRA) {
            int d = (Integer) e[0];
            if (d / 10000 == y) {
                Integer n = cnt.get(d);
                cnt.put(d, n == null ? 1 : n + 1);
                if (!h.containsKey(d)) h.put(d, (String) e[1]);
            }
        }

        // 대체공휴일: 설날·추석 연휴는 일요일/다른 공휴일과 겹칠 때,
        // 그 밖의 공휴일은 토·일요일/다른 공휴일과 겹칠 때 다음 첫 평일을 휴일로 지정
        Set<Integer> done = new HashSet<>();
        for (G g : gs) {
            if (!g.sub) continue;
            boolean multi = g.dates.length > 1, need = false, skip = false;
            for (int d : g.dates) {
                int w = dow(d);
                if (w == Calendar.SUNDAY || (!multi && w == Calendar.SATURDAY)) need = true;
                Integer n = cnt.get(d);
                if (n != null && n > 1) need = true;
                if (done.contains(d)) skip = true;
            }
            if (!need || skip) continue;
            int x = plus(g.dates[g.dates.length - 1], 1);
            while (dow(x) == Calendar.SATURDAY || dow(x) == Calendar.SUNDAY || h.containsKey(x)) x = plus(x, 1);
            h.put(x, "대체공휴일");
            for (int d : g.dates) done.add(d);
        }

        CACHE.put(y, h);
        return h;
    }

    /** 음력 설날(1/1), 부처님오신날(4/8), 추석(8/15)의 양력 날짜. 윤달은 제외. */
    private static int[] lunarDays(int y) {
        int[] r = {-1, -1, -1};
        try {
            android.icu.util.ChineseCalendar cc = new android.icu.util.ChineseCalendar();
            Calendar g = new GregorianCalendar(y, Calendar.JANUARY, 1);
            while (g.get(Calendar.YEAR) == y) {
                cc.setTimeInMillis(g.getTimeInMillis());
                if (cc.get(android.icu.util.Calendar.IS_LEAP_MONTH) == 0) {
                    int lm = cc.get(android.icu.util.Calendar.MONTH); // 0부터 시작
                    int ld = cc.get(android.icu.util.Calendar.DAY_OF_MONTH);
                    int k = key(y, g.get(Calendar.MONTH) + 1, g.get(Calendar.DAY_OF_MONTH));
                    if (lm == 0 && ld == 1) r[0] = k;
                    else if (lm == 3 && ld == 8) r[1] = k;
                    else if (lm == 7 && ld == 15) r[2] = k;
                }
                g.add(Calendar.DAY_OF_MONTH, 1);
            }
        } catch (Throwable ignored) {
            // 음력 계산이 불가능한 기기에서는 양력 공휴일만 표시
        }
        return r;
    }

    private Holidays() {
    }
}
