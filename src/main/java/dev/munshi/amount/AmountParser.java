package dev.munshi.amount;

import dev.munshi.amount.Amount.Measure;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads "dhai sau gram", "aadha kilo", "1/2 kg", "२ पैकेट" or "20 rupaye ka".
 * The language model only copies these words out of the message. Doing the arithmetic here means it can be tested
 * completely, and a kilo never becomes ten because a model had a bad moment.
 */
public final class AmountParser {

    private static final Map<String, BigDecimal> NUMBERS = new HashMap<>();
    private static final Map<String, Measure> MEASURES = new HashMap<>();
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal QUARTER = new BigDecimal("0.25");
    private static final Pattern FRACTION = Pattern.compile("(\\d+)/(\\d+)");
    private static final Pattern NUMBER = Pattern.compile("\\d+(\\.\\d+)?");

    private static final Set<String> GIVE = Set.of("do", "दो");
    private static final Set<String> VERBS = Set.of("bhej", "bhijwa", "de", "kar", "rehne", "hata", "likh", "rakh", "dila", "dal",
            "भेज", "दे", "कर", "हटा", "रहने");
    /** Words that people put around an amount. */
    private static final Set<String> AROUND = Set.of("ka", "ke", "ki", "ko", "wala", "wali", "wale", "bhar", "sa", "si", "se", "thoda",
            "thodi", "thode", "bas", "sirf", "only", "of", "the", "hi", "aur", "each", "some", "jitna", "का", "के", "की", "वाला", "भर", "थोड़ा", "सा")
            .stream().map(w -> Normalizer.normalize(w, Normalizer.Form.NFC)).collect(Collectors.toUnmodifiableSet());
    private static final Set<String> HUNDRED = Set.of("sau", "सौ");
    private static final Set<String> QUARTER_KILO = Set.of("pav", "paav", "pao", "पाव");
    private static final Map<String, BigDecimal> EXTRA = Map.of("sava", QUARTER, "sawa", QUARTER, "सवा", QUARTER,
            "saadhe", HALF, "sadhe", HALF, Normalizer.normalize("साढ़े", Normalizer.Form.NFC), HALF);

    static {
        number("1", "ek", "एक", "one", "a");
        number("2", "do", "दो", "two");
        number("3", "teen", "tin", "तीन", "three");
        number("4", "char", "chaar", "चार", "four");
        number("5", "paanch", "panch", "paach", "पांच", "पाँच", "five");
        number("6", "chhe", "che", "chah", "छह", "छः", "six");
        number("7", "saat", "सात", "seven");
        number("8", "aath", "aat", "आठ", "eight");
        number("9", "nau", "नौ", "nine");
        number("10", "das", "dus", "दस", "ten");
        number("11", "gyarah");
        number("12", "barah", "baarah", "बारह");
        number("15", "pandrah", "पंद्रह");
        number("20", "bees", "बीस", "twenty");
        number("25", "pachees", "pachis", "पच्चीस");
        number("30", "tees", "तीस");
        number("40", "chaalis", "chalis", "चालीस");
        number("50", "pachaas", "pachas", "पचास", "fifty");
        number("0.5", "aadha", "adha", "aadhi", "adhi", "aadhe", "आधा", "आधी", "half");
        number("0.75", "pauna", "paun", "पौन", "पौना");
        number("1.5", "dedh", "dhedh", "डेढ़", "डेढ़");
        number("2.5", "dhai", "dhaai", "adhai", "ढाई", "अढ़ाई");

        measure(Measure.GRAM, "gram", "grams", "gm", "gms", "g", "gr", "ग्राम");
        measure(Measure.KILO, "kilo", "kg", "kgs", "kilos", "kilogram", "किलो", "kilo's");
        measure(Measure.ML, "ml", "एमएल");
        measure(Measure.LITRE, "litre", "liter", "ltr", "lt", "l", "litres", "लीटर");
        measure(Measure.PIECE, "piece", "pieces", "pc", "pcs", "pis", "nag", "पीस");
        measure(Measure.DOZEN, "dozen", "darjan", "darzan", "दर्जन");
        measure(Measure.PACKET, "packet", "packets", "pack", "packs", "pkt", "pouch", "thaili", "bottle", "bottles", "botal",
                "dabba", "dabbe", "tikki", "jar", "tube", "box", "peti", "पैकेट", "बोतल", "डिब्बा", "bar", "strip", "can");
        measure(Measure.RUPEES, "rupaye", "rupay", "rupees", "rupee", "rupaiye", "rupya", "rs", "₹", "रुपये", "रुपए", "रूपये", "inr");
    }

    private AmountParser() {
    }

    /** Empty when no amount can be read: "thoda sa" is not a quantity, and guessing one would be wrong. */
    public static Optional<Amount> parse(String text) {
        List<String> words = split(text);
        BigDecimal total = null;
        Measure measure = null;
        boolean hundreds = false;
        BigDecimal plus = null;      // from "sava" (a quarter more) or "saadhe" (a half more)
        String before = "";
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            boolean last = i == words.size() - 1;
            boolean give = GIVE.contains(word) && (VERBS.contains(before) || total != null && last);
            before = word;
            if (give) {
                continue;            // "bhej do" is "please send", not two
            }
            BigDecimal number = number(word);
            if (number != null) {
                if (measure != null && measure != Measure.RUPEES) {
                    break;           // "2 packet 500 gram": the first amount is the answer
                }
                if (total != null && !hundreds && !word.contains("/")) {
                    return Optional.empty();      // "ek do kilo" means one or two: ask
                }
                total = total == null ? number : total.add(number);      // "do sau pachaas", "2 1/2"
                if (plus != null) {
                    total = total.add(plus);
                    plus = null;
                }
            } else if (HUNDRED.contains(word)) {
                total = (total == null ? BigDecimal.ONE : total).multiply(BigDecimal.valueOf(100));
                hundreds = true;
            } else if (EXTRA.containsKey(word)) {
                plus = EXTRA.get(word);
            } else if (QUARTER_KILO.contains(word)) {
                BigDecimal quarters = total == null ? BigDecimal.ONE : total;
                return Optional.of(new Amount(tidy(quarters.multiply(QUARTER)), Measure.KILO));
            } else if (MEASURES.containsKey(word) && measure == null) {
                measure = MEASURES.get(word);
            }
        }
        if (plus != null) {
            total = BigDecimal.ONE.add(plus);      // "sava kilo" = 1.25 kilo
        }
        if (total == null) {
            if (measure == null || measure == Measure.RUPEES) {
                return Optional.empty();
            }
            total = BigDecimal.ONE;                // "kilo bhar"
        }
        if (total.signum() <= 0) {
            return Optional.empty();
        }
        return Optional.of(new Amount(tidy(total), measure == null ? Measure.NONE : measure));
    }

    /** The words that have nothing to do with an amount, for example the brand in "surf excel 1". */
    public static List<String> otherWords(String text) {
        return split(text).stream().filter(w -> number(w) == null && !MEASURES.containsKey(w) && !HUNDRED.contains(w)
                && !QUARTER_KILO.contains(w) && !EXTRA.containsKey(w) && !AROUND.contains(w) && !VERBS.contains(w)).toList();
    }

    private static List<String> split(String text) {
        String clean = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        StringBuilder digits = new StringBuilder();
        for (char c : clean.toCharArray()) {
            digits.append(Character.isDigit(c) ? Character.forDigit(Character.digit(c, 10), 10) : c);
        }
        String spaced = digits.toString()
                .replace("½", " 1/2 ").replace("¼", " 1/4 ").replace("₹", " ₹ ")
                .replaceAll("(\\d)(?=[^\\d./\\s])", "$1 ")        // 500g -> 500 g
                .replaceAll("(?<=[^\\d./\\s])(\\d)", " $1")       // rs20 -> rs 20
                .replaceAll("[^\\p{L}\\p{M}\\p{N}./₹ ]", " ")
                .replaceAll("(?<!\\d)[./]|[./](?!\\d)", " ").strip();
        return spaced.isEmpty() ? List.of() : List.of(spaced.split("\\s+"));
    }

    private static BigDecimal number(String word) {
        Matcher fraction = FRACTION.matcher(word);
        if (fraction.matches() && !fraction.group(2).matches("0+")) {
            return new BigDecimal(fraction.group(1)).divide(new BigDecimal(fraction.group(2)), 3, RoundingMode.HALF_UP);
        }
        return NUMBER.matcher(word).matches() && word.length() < 8 ? new BigDecimal(word) : NUMBERS.get(word);
    }

    private static BigDecimal tidy(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private static void number(String value, String... words) {
        for (String word : words) {
            NUMBERS.put(Normalizer.normalize(word, Normalizer.Form.NFC), new BigDecimal(value));
        }
    }

    private static void measure(Measure measure, String... words) {
        for (String word : words) {
            MEASURES.put(Normalizer.normalize(word, Normalizer.Form.NFC), measure);
        }
    }
}
