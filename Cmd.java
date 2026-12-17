package com.walow.nagham;

import java.util.*;
import java.util.regex.*;

/** فهم الأوامر وطلبات الأغاني. جافا نقية بلا أندرويد. */
public class Cmd {

    public static String norm(String s) {
        if (s == null) return "";
        s = s.toLowerCase(Locale.ROOT);
        s = s.replaceAll("[\\u064B-\\u065F\\u0670\\u0640]", "");
        s = s.replaceAll("[أإآ]", "ا").replace('ة', 'ه').replace('ى', 'ي');
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') c = (char) ('0' + (c - '\u0660'));
            b.append(c);
        }
        return b.toString().replaceAll("[_\\-.()\\[\\]!?؟،,;:]", " ").replaceAll("\\s+", " ").trim();
    }

    /* ===== تنظيف أسماء الملفات ===== */
    static final String JUNK = "official|video|audio|lyrics?|clip|hd|hq|4k|1080p|720p|music|kbps|كليب|فيديو|حصريا|الرسمي|كلمات";

    public static String cleanName(String file) {
        String base = file.replaceAll("\\.[^.]+$", "");
        String c = base.replace('_', ' ');
        c = c.replaceAll("(?i)[(\\[{【][^)\\]}】]*(?:" + JUNK + ")[^)\\]}】]*[)\\]}】]", " ");
        c = c.replaceAll("(?i)(?:www\\.)?[\\w-]+\\.(?:com|net|org|info)\\b", " ");
        c = c.replaceAll("(?i)official\\s+(?:music\\s+)?(?:video|audio|clip)|lyrics? video|\\b\\d{2,3} ?kbps\\b|فيديو كليب|الكليب الرسمي", " ");
        c = c.replaceAll("\\(\\s*\\)|\\[\\s*\\]", " ").replaceAll("\\s+", " ");
        c = c.replaceAll("^[\\s\\-–—|]+|[\\s\\-–—|]+$", "").trim();
        return c.length() == 0 ? base : c;
    }

    static final Pattern ARTIST = Pattern.compile("^(.+?)\\s+[-–—]\\s+.+$");

    public static String artistFromName(String file) {
        java.util.regex.Matcher m = ARTIST.matcher(cleanName(file));
        if (!m.find()) return "";
        String a = m.group(1).trim();
        if (a.matches("^[\\d٠-٩ .]+$") || a.toLowerCase(Locale.ROOT).matches("^(track|تراك).*")) return "";
        return a;
    }

    /* ===== أرقام بالكلمات ===== */
    static final Map<String, Integer> NUMS = new HashMap<String, Integer>();
    static {
        String[][] w = {{"واحد", "واحده", "one"}, {"اثنين", "اثنان", "ثنين", "two"}, {"ثلاثه", "تلاته", "ثلاث", "three"},
                {"اربعه", "اربع", "four"}, {"خمسه", "خمس", "five"}, {"سته", "ست", "six"}, {"سبعه", "سبع", "seven"},
                {"ثمانيه", "ثمان", "eight"}, {"تسعه", "تسع", "nine"}, {"عشره", "عشر", "ten"}};
        for (int i = 0; i < w.length; i++) for (String x : w[i]) NUMS.put(x, i + 1);
        String[] tens = {"عشرين", "ثلاثين", "اربعين", "خمسين", "ستين", "سبعين", "ثمانين", "تسعين"};
        for (int i = 0; i < tens.length; i++) NUMS.put(tens[i], (i + 2) * 10);
    }

    /** "خمسه و عشرين" تصبح 25 */
    static String words2num(String s) {
        String[] t = s.split(" ");
        StringBuilder out = new StringBuilder();
        int cur = -1;
        boolean joined = false;
        for (int i = 0; i < t.length; i++) {
            String w = t[i];
            boolean j = false;
            if (!NUMS.containsKey(w) && w.startsWith("و") && NUMS.containsKey(w.substring(1))) { w = w.substring(1); j = true; }
            if (w.equals("و") && cur >= 0) { joined = true; continue; }
            if (NUMS.containsKey(w)) {
                int v = NUMS.get(w);
                if ((j || joined) && cur > 0 && cur < 10 && v >= 20 && v < 100) cur += v;
                else { if (cur >= 0) out.append(cur).append(' '); cur = v; }
                joined = false;
            } else {
                if (cur >= 0) { out.append(cur).append(' '); cur = -1; }
                if (joined) { out.append("و "); joined = false; }
                out.append(t[i]).append(' ');
            }
        }
        if (cur >= 0) out.append(cur);
        return out.toString().trim();
    }

    /* ===== أوامر القيادة ===== */
    static final Map<String, String[]> DRIVE = new LinkedHashMap<String, String[]>();
    static {
        DRIVE.put("stop", new String[]{"قف", "وقف", "توقف", "اسكت", "ايقاف", "قف الاغنيه", "وقف الاغنيه", "وقف الموسيقى", "stop", "pause"});
        DRIVE.put("play", new String[]{"تابع", "كمل", "استمر", "كمل الاغنيه", "شغل", "تشغيل", "شغل الموسيقى", "play", "resume", "continue"});
        DRIVE.put("next", new String[]{"التالي", "التاليه", "الاغنيه التاليه", "اغنيه بعدها", "الاغنيه بعدها", "الاغنيه التي بعدها", "الاغنيه الي بعدها", "اغنيه بعده", "بعدها", "بعده", "next", "skip", "next song"});
        DRIVE.put("prev", new String[]{"السابق", "السابقه", "الاغنيه السابقه", "اغنيه قبلها", "الاغنيه قبلها", "الاغنيه التي قبلها", "الاغنيه الي قبلها", "قبلها", "previous", "back", "previous song"});
        DRIVE.put("up", new String[]{"ارفع الصوت", "رفع الصوت", "علي الصوت", "اعلي الصوت", "زيد الصوت", "volume up", "louder"});
        DRIVE.put("down", new String[]{"خفض الصوت", "اخفض الصوت", "وطي الصوت", "نزل الصوت", "قلل الصوت", "volume down", "quieter"});
    }

    /* "نعم" و"نغما" أخطاء شائعة في سماع كلمة نغم. و"نغم والو" اسم التطبيق */
    static final Pattern WAKE = Pattern.compile("^(نغم|نعم|نغما|النغم|انغم|والو|negham|nagham|naghm|nagam|walow)(?: (?:والو|walow))?(?= |$)");

    /** النص بعد كلمة النداء، أو null إذا كانت مطلوبة وغير موجودة */
    public static String afterWake(String text, boolean need) {
        String c = norm(text);
        java.util.regex.Matcher m = WAKE.matcher(c);
        if (m.find()) return c.substring(m.end()).trim();
        return need ? null : c;
    }

    public static String driveCmd(String text, boolean needWake) {
        String c = afterWake(text, needWake);
        if (c == null || c.length() == 0 || c.split(" ").length > 4) return null;
        for (Map.Entry<String, String[]> e : DRIVE.entrySet())
            for (String x : e.getValue()) if (norm(x).equals(c)) return e.getKey();
        return null;
    }

    static boolean has(String re, String s) { return Pattern.compile(re).matcher(s).find(); }

    /** "أطفئ بعد نصف ساعة" تعيد 30، وغير ذلك 0 */
    public static int sleepMinutes(String text, boolean needWake) {
        String c = afterWake(text, needWake);
        if (c == null) return 0;
        c = words2num(c);
        if (!has("(اطفي|اطفئ|طفي|طفئ|وقف|توقف|ايقاف|نام|اسكت|مؤقت|sleep|stop|turn off)", c)) return 0;
        if (!has("(دقيقه|دقيقتين|دقايق|دقائق|ساعه|ساعتين|ساعات|minute|hour)", c)) return 0;
        if (c.contains("دقيقتين")) return 2;
        java.util.regex.Matcher m = Pattern.compile("(\\d+) ?(?:دقيقه|دقايق|دقائق|minute)").matcher(c);
        if (m.find()) return Integer.parseInt(m.group(1));
        int extra = has("نصف|half|(^| )نص( |$)", c) ? 30 : has("ربع|quarter", c) ? 15 : has("ثلث", c) ? 20 : 0;
        if (c.contains("ساعتين")) return 120 + extra;
        m = Pattern.compile("(\\d+) ?(?:ساعه|ساعات|hour)").matcher(c);
        if (m.find()) return Integer.parseInt(m.group(1)) * 60 + extra;
        if (has("(?:نصف|نص|ربع|ثلث|half|quarter) (?:an )?(?:ال)?(?:ساعه|hour)", c)) return extra;
        if (has("ساعه|hour", c)) return 60 + extra;
        return 0;
    }

    public static boolean cancelTimer(String text) {
        return has("(الغ|الغي|الغاء|cancel).*(مؤقت|timer)", norm(text));
    }

    /* ===== طلبات الأغاني ===== */
    static final String SPLIT = "(?:^| )(?:و ?بعدها|و ?بعدين|و ?بعده|و ?بعد ذلك|بعدها|بعدين|بعده|بعد ذلك|ثم|and then|after that|then|next)(?= |$)";
    static final String FILLER = "(?:^| )(?:شغل|شغلي|شغللي|اريد|اسمع|سمعني|حط|اغنيه|الاغنيه|اغاني|الاغاني|للفنان|للفنانه|الفنان|الفنانه|للمطرب|المطرب|المطربه|songs|artist|by|رقم|play|the|song|number|i want)(?= |$)";

    public static class Result {
        public List<Song> found = new ArrayList<Song>();
        public List<String> missing = new ArrayList<String>();
    }

    static double bigram(String a, String b) {
        a = a.replace(" ", ""); b = b.replace(" ", "");
        if (a.length() < 2 || b.length() < 2) return 0;
        List<String> pool = new ArrayList<String>();
        for (int i = 0; i < b.length() - 1; i++) pool.add(b.substring(i, i + 2));
        int total = a.length() - 1 + pool.size(), hit = 0;
        for (int i = 0; i < a.length() - 1; i++) if (pool.remove(a.substring(i, i + 2))) hit++;
        return 2.0 * hit / total;
    }

    static double score(String q, String name) {
        name = norm(name);
        if (q.length() == 0 || name.length() == 0) return 0;
        if (q.equals(name)) return 1;
        if ((" " + name + " ").contains(" " + q + " ")) return .9;
        if (q.length() > 2 && name.contains(q)) return .8;
        return .75 * bigram(q, name);
    }

    static double songScore(String q, Song s) {
        return Math.max(Math.max(score(q, s.nick), score(q, s.title())), score(q, s.file.replaceAll("\\.[^.]+$", "")));
    }

    static class Best { Song song; double top; }

    static Best best(String q, List<Song> songs) {
        Best b = new Best();
        for (Song s : songs) { double v = songScore(q, s); if (v > b.top) { b.top = v; b.song = s; } }
        return b;
    }

    static List<Song> byArtist(String q, List<Song> songs) {
        List<String> names = new ArrayList<String>();
        for (Song s : songs) { String a = norm(s.artist()); if (a.length() > 0 && !names.contains(a)) names.add(a); }
        for (String a : names) {
            List<Song> theirs = new ArrayList<Song>();
            for (Song s : songs) if (norm(s.artist()).equals(a)) theirs.add(s);
            for (String f : new String[]{a, "ل" + a}) {
                String pad = " " + q + " ";
                if (!q.equals(f) && pad.contains(" " + f + " ")) {
                    Best b = best(pad.replace(" " + f + " ", " ").trim(), theirs);
                    if (b.top >= .4) return Collections.singletonList(b.song);
                }
            }
        }
        List<String> forms = new ArrayList<String>();
        forms.add(q);
        if (q.startsWith("ل")) forms.add(q.substring(1));
        double top = 0;
        List<String> found = new ArrayList<String>();
        for (String a : names) {
            double v = 0;
            for (String f : forms) v = Math.max(v, score(f, a));
            if (v > top) { top = v; found.clear(); found.add(a); } else if (v == top && v > 0) found.add(a);
        }
        if (top < .6) return null;
        Best b = best(q, songs);
        if (b.top > top || (b.top == top && top < .9)) return null;
        List<Song> out = new ArrayList<Song>();
        for (Song s : songs) if (found.contains(norm(s.artist()))) out.add(s);
        return out;
    }

    static Song byNo(List<Song> songs, int n) {
        for (Song s : songs) if (s.no == n) return s;
        return null;
    }

    static void findSongs(String part, List<Song> songs, Result r) {
        String q = words2num(norm(part).replaceAll(FILLER, " ").replaceAll("\\s+", " ").trim());
        q = q.replace(" و ", " ").trim();
        if (q.length() == 0) return;
        if (q.matches("[\\d ]+")) {
            for (String n : q.split(" ")) {
                if (n.length() == 0) continue;
                Song s = byNo(songs, Integer.parseInt(n));
                if (s != null) r.found.add(s); else r.missing.add(n);
            }
            return;
        }
        java.util.regex.Matcher m = Pattern.compile("^(?:تراك|track) ?(\\d+)$").matcher(q);
        if (m.find()) {
            int n = Integer.parseInt(m.group(1));
            Pattern p = Pattern.compile("(?:track|تراك) ?0*" + n + "(?!\\d)");
            for (Song s : songs) if (p.matcher(norm(s.file)).find()) { r.found.add(s); return; }
            Song s = byNo(songs, n);
            if (s != null) r.found.add(s); else r.missing.add(part.trim());
            return;
        }
        if (q.matches("^(?:ال)?مفضله$|^(?:my )?favou?rites?$")) {
            int before = r.found.size();
            for (Song s : songs) if (s.fav) r.found.add(s);
            if (r.found.size() == before) r.missing.add("المفضلة فارغة");
            return;
        }
        List<Song> art = byArtist(q, songs);
        if (art != null) { r.found.addAll(art); return; }
        Best b = best(q, songs);
        if (b.top >= .4) r.found.add(b.song); else r.missing.add(part.trim());
    }

    public static Result parse(String text, List<Song> songs) {
        Result r = new Result();
        String t = norm(text.replace("،", " ثم ").replace(",", " ثم "));
        for (String part : t.split(SPLIT)) if (part != null && part.trim().length() > 0) findSongs(part, songs, r);
        return r;
    }

    public static String clock(long ms) {
        long t = Math.max(0, ms) / 1000, h = t / 3600, m = (t / 60) % 60, s = t % 60;
        return h > 0 ? h + ":" + (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s : m + ":" + (s < 10 ? "0" : "") + s;
    }
}
