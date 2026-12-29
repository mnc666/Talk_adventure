package com.englishwei.app;

import com.englishwei.app.domain.PronunciationFeedback;
import java.util.Arrays;
import java.util.Collections;

public final class PronunciationFeedbackTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    @org.junit.Test public void summaryOnlyDoesNotInventErrors() {
        PronunciationFeedback f = new PronunciationFeedback();
        check(f.render(null).equals("暂时没有具体错音信息"));
        check(f.render("null").equals("暂时没有具体错音信息"));
        check(PronunciationFeedback.total("7.0") == 7);
        check(PronunciationFeedback.total("0") == 0);
        check(PronunciationFeedback.total("100.00") == 100);
    }

    @org.junit.Test public void missingAndCorruptScoresCannotBeSavedAsZero() {
        for (String s : new String[]{null,"","null","NaN","-1","101","100.01","5.5","oops","1e2"}) {
            try {
                PronunciationFeedback.total(s);
                throw new AssertionError("Accepted invalid score");
            } catch (IllegalArgumentException expected) {
                // Require a new response, never write a result on parse failure.
            }
        }
    }

    @org.junit.Test public void repeatedWordsKeepTheirOwnEvidenceAndScore() {
        PronunciationFeedback f = new PronunciationFeedback();
        f.addWord(1,"cup","91",Collections.emptyList());
        f.addWord(2,"of","75.50",null);
        f.addWord(3,"cup","48",Arrays.asList("音素 p 漏读","音素 p 漏读","第 1 音节发音需调整"));
        String detail = f.render("第 3 词 cup · 音素 p 漏读");
        check(detail.startsWith("第 3 词 cup · 音素 p 漏读，第 1 音节发音需调整"));
        check(detail.indexOf("漏读") == detail.lastIndexOf("漏读"));
        check(detail.contains("1. cup 91 分") && detail.contains("2. of 75.5 分") && detail.contains("3. cup 48 分"));
    }

    @org.junit.Test public void lowScoresAloneAreNotPhonemeEvidence() {
        PronunciationFeedback f = new PronunciationFeedback();
        f.addWord(1,"a","11",null);
        f.addWord(2,"cup","9",Collections.emptyList());
        String detail = f.render("");
        check(detail.startsWith("暂时没有具体错音信息"));
        check(!detail.contains("漏读") && !detail.contains("替换") && !detail.contains("错读"));
    }

    @org.junit.Test public void malformedOptionalWordScoresDoNotHideRealErrors() {
        PronunciationFeedback f = new PronunciationFeedback();
        f.addWord(1,"coffee","NaN",Arrays.asList(" ",null,"音素 f 替换"));
        f.addWord(2,"shop","600",null);
        check(f.render("").equals("第 1 词 coffee · 音素 f 替换"));
    }

    @org.junit.Test public void preservesExplicitSummaryWhenNoStructuredEvidenceExists() {
        PronunciationFeedback f = new PronunciationFeedback();
        f.addWord(1,"coffee","41.00",null);
        check(f.render("第 2 音节发音需调整").equals("第 2 音节发音需调整"));
    }

    @org.junit.Test public void invalidRecordingNamesTheStepWithoutLeakingTheAnswer() {
        check(PronunciationFeedback.invalid("PASSAGE","没有听到清晰人声").equals("整段原文 · 没有听到清晰人声"));
        check(PronunciationFeedback.invalid("SENTENCE","录音无声").startsWith("本句"));
        check(PronunciationFeedback.invalid("WORD",null).equals("这个单词 · 录音无效"));
        check(PronunciationFeedback.invalid("PHRASE","").startsWith("这组短语"));
    }
}
