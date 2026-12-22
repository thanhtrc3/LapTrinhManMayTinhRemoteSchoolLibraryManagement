package com.library.common.util;

import java.text.Normalizer;
import java.util.Locale;

public class FuzzySearchUtil {

    private FuzzySearchUtil() {
    }

    /**
     * Chuẩn hoá chuỗi:
     * - Dùng java.text.Normalizer Form.NFD
     * - replaceAll("\\p{InCombiningDiacriticalMarks}+","")
     * - đ/Đ → d
     * - lowercase
     * - gộp khoảng trắng (trim + replaceAll("\\s+", " "))
     */
    public static String normalize(String input) {
        if (input == null) {
            return "";
        }
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD);
        normalized = normalized.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        normalized = normalized.replace('đ', 'd').replace('Đ', 'd');
        normalized = normalized.toLowerCase(Locale.ROOT);
        normalized = normalized.trim().replaceAll("\\s+", " ");
        return normalized;
    }

    /**
     * Thuật toán Levenshtein tính khoảng cách chỉnh sửa giữa 2 chuỗi.
     */
    public static int levenshtein(String s1, String s2) {
        if (s1 == null && s2 == null) {
            return 0;
        }
        if (s1 == null) {
            return s2.length();
        }
        if (s2 == null) {
            return s1.length();
        }

        int len1 = s1.length();
        int len2 = s2.length();

        int[] prev = new int[len2 + 1];
        int[] curr = new int[len2 + 1];

        for (int j = 0; j <= len2; j++) {
            prev[j] = j;
        }

        for (int i = 1; i <= len1; i++) {
            curr[0] = i;
            char c1 = s1.charAt(i - 1);
            for (int j = 1; j <= len2; j++) {
                char c2 = s2.charAt(j - 1);
                int cost = (c1 == c2) ? 0 : 1;
                curr[j] = Math.min(
                        Math.min(curr[j - 1] + 1, prev[j] + 1),
                        prev[j - 1] + cost
                );
            }
            System.arraycopy(curr, 0, prev, 0, len2 + 1);
        }

        return prev[len2];
    }

    /**
     * So khớp mờ:
     * Chuẩn hoá keyword và từng field, trả về true nếu:
     * - keyword rỗng: khớp tất cả
     * - 1 field chứa keyword hoặc bắt đầu bằng keyword
     * - toàn field khớp với Levenshtein <= 2 (khi cả hai đủ dài >= 3)
     * - có từ trong field bắt đầu bằng keyword hoặc khớp Levenshtein giới hạn theo độ dài từ
     * - cụm từ con (sliding window) khớp Levenshtein <= 2
     */
    public static boolean matches(String keyword, String... fields) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return true;
        }
        String normKw = normalize(keyword);
        if (normKw.isEmpty()) {
            return true;
        }

        if (fields == null || fields.length == 0) {
            return false;
        }

        String[] kwWords = normKw.split(" ");
        int kwWordCount = kwWords.length;

        for (String field : fields) {
            if (field == null) {
                continue;
            }
            String normField = normalize(field);
            if (normField.isEmpty()) {
                continue;
            }

            // 1. Chứa keyword hoặc tiền tố khớp toàn chuỗi
            if (normField.contains(normKw) || normField.startsWith(normKw)) {
                return true;
            }

            // 2. Toàn bộ field so với keyword có khoảng cách Levenshtein <= 2 (chỉ khi đủ dài >= 3)
            if (Math.min(normKw.length(), normField.length()) >= 3
                    && levenshtein(normKw, normField) <= 2) {
                return true;
            }

            String[] fieldWords = normField.split(" ");

            // 3. Tiền tố khớp hoặc Levenshtein giới hạn theo độ dài với từng từ trong field
            for (String word : fieldWords) {
                if (word.startsWith(normKw)) {
                    return true;
                }
                int maxDist = Math.min(2, Math.max(0, Math.min(normKw.length(), word.length()) - 1));
                if (maxDist > 0 && levenshtein(normKw, word) <= maxDist) {
                    return true;
                }
            }

            // 4. Nếu keyword gồm nhiều từ, kiểm tra sliding window có cùng số từ trong field
            if (kwWordCount > 1 && fieldWords.length >= kwWordCount) {
                for (int i = 0; i <= fieldWords.length - kwWordCount; i++) {
                    StringBuilder window = new StringBuilder();
                    for (int j = 0; j < kwWordCount; j++) {
                        if (j > 0) window.append(" ");
                        window.append(fieldWords[i + j]);
                    }
                    String windowStr = window.toString();
                    if (levenshtein(normKw, windowStr) <= 2) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    /**
     * Chấm điểm độ liên quan giữa keyword và các trường (số càng nhỏ càng khớp chính xác;
     * ưu tiên trường đầu tiên là tựa sách, rồi đến tác giả/thể loại, cuối cùng mới đến khớp mờ Levenshtein).
     */
    public static int score(String keyword, String... fields) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return 0;
        }
        String normKw = normalize(keyword);
        if (normKw.isEmpty()) {
            return 0;
        }
        if (fields == null || fields.length == 0) {
            return Integer.MAX_VALUE;
        }

        String[] kwWords = normKw.split(" ");
        int kwWordCount = kwWords.length;
        int best = Integer.MAX_VALUE;

        for (int fieldIdx = 0; fieldIdx < fields.length; fieldIdx++) {
            String field = fields[fieldIdx];
            if (field == null) continue;
            String normField = normalize(field);
            if (normField.isEmpty()) continue;

            // Ưu tiên tựa sách (fieldIdx == 0) hơn tác giả/thể loại/ISBN
            int fieldPenalty = (fieldIdx == 0) ? 0 : 10;

            if (normField.equals(normKw)) {
                best = Math.min(best, fieldPenalty);
                continue;
            }
            if (normField.startsWith(normKw)) {
                best = Math.min(best, 1 + fieldPenalty);
                continue;
            }
            if (normField.contains(normKw)) {
                best = Math.min(best, 2 + fieldPenalty);
                continue;
            }

            String[] fieldWords = normField.split(" ");
            for (String word : fieldWords) {
                if (word.startsWith(normKw)) {
                    best = Math.min(best, 3 + fieldPenalty);
                } else {
                    int maxDist = Math.min(2, Math.max(0, Math.min(normKw.length(), word.length()) - 1));
                    if (maxDist > 0) {
                        int d = levenshtein(normKw, word);
                        if (d <= maxDist) {
                            best = Math.min(best, 20 + d * 10 + fieldPenalty);
                        }
                    }
                }
            }

            if (Math.min(normKw.length(), normField.length()) >= 3) {
                int d = levenshtein(normKw, normField);
                if (d <= 2) {
                    best = Math.min(best, 18 + d * 10 + fieldPenalty);
                }
            }

            if (kwWordCount > 1 && fieldWords.length >= kwWordCount) {
                for (int i = 0; i <= fieldWords.length - kwWordCount; i++) {
                    StringBuilder window = new StringBuilder();
                    for (int j = 0; j < kwWordCount; j++) {
                        if (j > 0) window.append(" ");
                        window.append(fieldWords[i + j]);
                    }
                    int d = levenshtein(normKw, window.toString());
                    if (d <= 2) {
                        best = Math.min(best, 19 + d * 10 + fieldPenalty);
                    }
                }
            }
        }

        return best;
    }
}
