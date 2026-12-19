package dev.munshi.catalogue;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Hindi typed in English letters has no fixed spelling: aloo, aalu and alu are one potato.
 * This turns a word into how it sounds, so that all three become the same key. Devanagari passes through unchanged.
 */
public final class Sound {

    /** Words that say nothing about which product is meant. */
    private static final Set<String> FILLER = Set.of(
            "wala", "wali", "wale", "ka", "ki", "ke", "ko", "aur", "bhi", "bhaiya", "bhai", "ji", "please", "plz", "the",
            "packet", "pack", "pouch", "bottle", "katta", "dena", "do", "chahiye", "bhej", "bhejo", "kal", "same", "wahi", "vahi", "usual", "wo", "woh", "ye", "yeh",
            "का", "की", "के", "वाला", "वाली", "वाले", "पैकेट", "और");

    private Sound() {
    }

    public static List<String> words(String text) {
        // In Hindi letters the dot below (ज़ / ज) and the two nasal signs (ँ / ं) are mixed up all the time.
        String clean = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT)
                .replace("\u093C", "").replace('\u0901', '\u0902')
                .replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").strip();
        // The English "and" sounds like "anda", an egg
        return Arrays.stream(clean.split(" ")).filter(w -> !w.isEmpty() && !w.equals("and")).toList();
    }

    /** The sound keys of the words that matter. */
    public static List<String> keys(String text) {
        List<String> all = words(text);
        List<String> useful = all.stream().filter(w -> !FILLER.contains(w)).map(Sound::key).toList();
        return useful.isEmpty() ? all.stream().map(Sound::key).toList() : useful;
    }

    public static String key(String word) {
        if (word.chars().anyMatch(c -> c > 127)) {
            return word;
        }
        String k = word
                .replace("chh", "ch").replace("ph", "f").replace("sh", "s").replace("th", "t").replace("dh", "d")
                .replace("ee", "i").replace("oo", "u").replace("ou", "u").replace("ai", "e").replace("ay", "e")
                .replace("w", "v").replace("z", "j").replace("y", "i")
                .replaceAll("(.)\\1+", "$1");
        // a final "h" or "a" is written or left out at random: anda / and, masalah / masala
        if (k.length() > 3) {
            k = k.replaceAll("[ha]+$", "");
        }
        return k;
    }
}
