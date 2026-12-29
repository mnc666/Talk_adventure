package com.englishwei.app.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Convert only the assessment evidence returned by the server into the text stored in Attempt. */
public final class PronunciationFeedback {
    private static final String NO_DETAIL = "暂时没有具体错音信息";
    private static final Pattern SCORE = Pattern.compile("[0-9]{1,3}(?:\\.[0-9]{1,6})?");
    private final List<String> details = new ArrayList<>();
    private final List<String> marks = new ArrayList<>();
    private int wordCount;

    private static String join(String separator, Iterable<String> lines) {
        StringBuilder result = new StringBuilder();
        for (String line : lines) {
            if (result.length() > 0) result.append(separator);
            result.append(line);
        }
        return result.toString();
    }

    private static String clean(String text) {
        if (text == null) return "";
        String s = text.trim();
        return s.equalsIgnoreCase("null") ? "" : s;
    }

    private static String score(String raw) {
        String s = clean(raw);
        if (!SCORE.matcher(s).matches() || Double.parseDouble(s) > 100) return "";
        return s.indexOf('.') < 0 ? s : s.replaceFirst("0+$", "").replaceFirst("\\.$", "");
    }

    /** An invalid or missing score cannot produce a zero mark. */
    public static int total(String raw) {
        String s = score(raw);
        if (s.isEmpty() || s.indexOf('.') >= 0) throw new IllegalArgumentException("Missing assessment score");
        return Integer.parseInt(s);
    }

    public void addWord(int ordinal, String word, String rawScore, List<String> issues) {
        String text = clean(word);
        if (text.isEmpty() || ordinal < 1) return;
        wordCount++;
        String name = "第 " + ordinal + " 词 " + text;
        String mark = score(rawScore);
        if (!mark.isEmpty()) marks.add(ordinal + ". " + text + " " + mark + " 分");
        Set<String> evidence = new LinkedHashSet<>();
        if (issues != null) {
            for (String issue : issues) {
                String value = clean(issue);
                if (!value.isEmpty() && !NO_DETAIL.equals(value)) evidence.add(value);
            }
        }
        if (!evidence.isEmpty()) details.add(name + " · " + join("，", evidence));
    }

    public String render(String summary) {
        String fallback = clean(summary);
        // The gateway also sends the same findings as a summary. Do not display them twice.
        String detail = details.isEmpty() ? (fallback.isEmpty() ? NO_DETAIL : fallback)
                : join("\n", details);
        if (wordCount > 1 && !marks.isEmpty()) {
            detail += "\n逐词得分\n" + join("　", marks);
        }
        return detail;
    }

    public static String invalid(String type, String reason) {
        String label;
        switch (type == null ? "" : type) {
            case "WORD": label = "这个单词"; break;
            case "PHRASE": label = "这组短语"; break;
            case "SENTENCE": label = "本句"; break;
            case "PASSAGE": label = "整段原文"; break;
            default: label = "本次跟读"; break;
        }
        String detail = clean(reason);
        return label + " · " + (detail.isEmpty() ? "录音无效" : detail);
    }
}
