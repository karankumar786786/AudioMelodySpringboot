package me.one_org.melody.Recommendation;

import java.util.*;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Enums.StatusEnum;
import me.one_org.melody.Lake.UserTaste;
import me.one_org.melody.Recommendation.SessionTasteStore.SessionTaste;

/**
 * Recommendations ko rank (order) karne wala engine.
 *
 * Har candidate gaane ko seed gaane ke hisaab se points milte hain (scoreCandidate):
 *   genre (40 tak) + language (20) + Recombee rank (30 tak) + artist (15 tak) + album (10)
 *   + country (5) + popularity (10 tak) + random (3 tak) + awaaz ki similarity (15 tak)
 * Phir zyada points wale pehle, PAR ek artist / album ke max N gaane hi (diversity), taaki user ko
 * ek hi artist ke 10 gaane na milein. Jagah bache to aakhir me ye limit dheeli karte hain.
 */
@Component
@Slf4j
public class RecommendationRankingEngine {

    public static final int DEFAULT_MAX_PER_ARTIST = 2;
    public static final int DEFAULT_MAX_PER_ALBUM = 2;

    /** Ek gaana aur uske points. */
    public static record ScoredCandidate(SongDto song, double score) {}

    /**
     * Candidates ko seed gaane ke hisaab se rank karo aur variety rakho.
     *
     * @param seedSong jis gaane jaise gaane chahiye (home / user feed me null ho sakta hai)
     * @param recombeeCandidates Recombee ke suggestions (unka order bhi points deta hai)
     * @param dbCandidates database se laaye gaane
     * @param excludedIds ye gaane nahi chahiye (queue me, history me, dislike kiye)
     * @param targetCount kitne gaane lautane hain
     * @param maxPerArtist ek artist ke max kitne gaane
     * @param maxPerAlbum ek album ke max kitne gaane
     */
    public List<SongDto> rankAndDiversify(
            Song seedSong,
            List<SongDto> recombeeCandidates,
            List<Song> dbCandidates,
            Set<String> excludedIds,
            int targetCount,
            int maxPerArtist,
            int maxPerAlbum) {
        return rankAndDiversify(seedSong, null, recombeeCandidates, dbCandidates, excludedIds,
                targetCount, maxPerArtist, maxPerAlbum);
    }

    /**
     * Upar wala hi, bas saath me {@code seedAudio} (awaaz) se similarity ke points bhi (seedAudio null ho sakta hai).
     */
    public List<SongDto> rankAndDiversify(
            Song seedSong,
            AudioProfile seedAudio,
            List<SongDto> recombeeCandidates,
            List<Song> dbCandidates,
            Set<String> excludedIds,
            int targetCount,
            int maxPerArtist,
            int maxPerAlbum) {

        Set<String> excludes = new HashSet<>();
        if (excludedIds != null) {
            for (String ex : excludedIds) {
                if (ex != null && !ex.isBlank()) excludes.add(ex.trim());
            }
        }
        if (seedSong != null && seedSong.getId() != null) {
            excludes.add(seedSong.getId().trim());
        }

        // Recombee ke har gaane ki position yaad rakho (0 = Recombee ka sabse pehla suggestion)
        Map<String, Integer> recombeeRankMap = new HashMap<>();
        Map<String, SongDto> candidatePool = new LinkedHashMap<>();

        if (recombeeCandidates != null) {
            for (int i = 0; i < recombeeCandidates.size(); i++) {
                SongDto dto = recombeeCandidates.get(i);
                if (dto != null && dto.id() != null && !excludes.contains(dto.id())) {
                    if (dto.status() == null || dto.status() == StatusEnum.ACTIVE) {
                        recombeeRankMap.put(dto.id(), i);
                        candidatePool.put(dto.id(), dto);
                    }
                }
            }
        }

        if (dbCandidates != null) {
            for (Song s : dbCandidates) {
                if (s != null && s.getId() != null && !excludes.contains(s.getId())) {
                    if (s.getStatus() == null || s.getStatus() == StatusEnum.ACTIVE) {
                        candidatePool.putIfAbsent(s.getId(), SongDto.fromEntity(s));
                    }
                }
            }
        }

        if (candidatePool.isEmpty()) {
            return List.of();
        }

        // 1. Har candidate ko points do
        List<ScoredCandidate> scoredList = new ArrayList<>(candidatePool.size());
        for (SongDto candidate : candidatePool.values()) {
            double score = scoreCandidate(candidate, seedSong, seedAudio, recombeeRankMap.get(candidate.id()));
            scoredList.add(new ScoredCandidate(candidate, score));
        }

        // Zyada points wale pehle
        scoredList.sort((a, b) -> Double.compare(b.score(), a.score()));

        // 2. Variety: ek artist / album ke limit se zyada gaane mat lo
        List<SongDto> selected = new ArrayList<>(Math.min(targetCount, scoredList.size()));
        List<ScoredCandidate> deferredDueToQuotas = new ArrayList<>();

        Map<String, Integer> artistCount = new HashMap<>();
        Map<String, Integer> albumCount = new HashMap<>();

        for (ScoredCandidate item : scoredList) {
            if (selected.size() >= targetCount) {
                break;
            }

            SongDto song = item.song();
            Set<String> songArtists = parseArtistSet(song.artistName());
            String primaryArtist = getPrimaryArtistKey(song.artistName());
            String albumKey = getNormalizedKey(song.album());

            int currentAlbumCount = (albumKey != null) ? albumCount.getOrDefault(albumKey, 0) : 0;
            boolean albumLimitReached = (albumKey != null) && (currentAlbumCount >= maxPerAlbum);

            // "A, B" jaise gaane me dono artists ki limit check karo
            boolean artistLimitReached = false;
            for (String artistKey : songArtists) {
                if (artistCount.getOrDefault(artistKey, 0) >= maxPerArtist) {
                    artistLimitReached = true;
                    break;
                }
            }
            if (songArtists.isEmpty() && artistCount.getOrDefault(primaryArtist, 0) >= maxPerArtist) {
                artistLimitReached = true;
            }

            if (artistLimitReached || albumLimitReached) {
                deferredDueToQuotas.add(item);
                continue;
            }

            selected.add(song);
            for (String artistKey : songArtists) {
                artistCount.put(artistKey, artistCount.getOrDefault(artistKey, 0) + 1);
            }
            if (songArtists.isEmpty()) {
                artistCount.put(primaryArtist, artistCount.getOrDefault(primaryArtist, 0) + 1);
            }
            if (albumKey != null) {
                albumCount.put(albumKey, currentAlbumCount + 1);
            }
        }

        // 3. Limits ki wajah se list poori nahi hui to bache hue gaane bina limit ke jod do
        if (selected.size() < targetCount && !deferredDueToQuotas.isEmpty()) {
            for (ScoredCandidate item : deferredDueToQuotas) {
                if (selected.size() >= targetCount) break;
                selected.add(item.song());
            }
        }

        log.debug("RecommendationRankingEngine selected {} diverse songs (target {}) from pool of {}",
                selected.size(), targetCount, candidatePool.size());

        return selected;
    }

    /** Shortcut overload (kam parameters, baaki defaults). */
    public List<SongDto> rankAndDiversify(
            Song seedSong,
            List<SongDto> recombeeCandidates,
            List<Song> dbCandidates,
            Set<String> excludedIds,
            int targetCount) {
        return rankAndDiversify(
                seedSong,
                recombeeCandidates,
                dbCandidates,
                excludedIds,
                targetCount,
                DEFAULT_MAX_PER_ARTIST,
                DEFAULT_MAX_PER_ALBUM
        );
    }

    /** Shortcut overload (kam parameters, baaki defaults). */
    public List<SongDto> rankAndDiversify(
            Song seedSong,
            AudioProfile seedAudio,
            List<SongDto> recombeeCandidates,
            List<Song> dbCandidates,
            Set<String> excludedIds,
            int targetCount) {
        return rankAndDiversify(seedSong, seedAudio, recombeeCandidates, dbCandidates, excludedIds,
                targetCount, DEFAULT_MAX_PER_ARTIST, DEFAULT_MAX_PER_ALBUM);
    }

    /**
     * Same as {@link #rankAndDiversify(Song, AudioProfile, List, List, Set, int, int, int)},
     * but strictly prioritizes candidates matching {@code seedSong.getLanguage()} first and
     * only fills remaining slots with other languages when same-language candidates are insufficient.
     */
    public List<SongDto> rankAndDiversifyLanguageFirst(
            Song seedSong,
            AudioProfile seedAudio,
            List<SongDto> recombeeCandidates,
            List<Song> dbCandidates,
            Set<String> excludedIds,
            int targetCount) {
        if (!hasLanguage(seedSong) || targetCount <= 0) {
            return rankAndDiversify(seedSong, seedAudio, recombeeCandidates, dbCandidates, excludedIds,
                    targetCount, DEFAULT_MAX_PER_ARTIST, DEFAULT_MAX_PER_ALBUM);
        }
        String seedLang = seedSong.getLanguage();
        List<SongDto> sameRecombee = new ArrayList<>();
        List<SongDto> otherRecombee = new ArrayList<>();
        partitionDtosByLanguage(recombeeCandidates, seedLang, sameRecombee, otherRecombee);

        List<Song> sameDb = new ArrayList<>();
        List<Song> otherDb = new ArrayList<>();
        partitionEntitiesByLanguage(dbCandidates, seedLang, sameDb, otherDb);

        List<SongDto> selected = new ArrayList<>(rankAndDiversify(
                seedSong, seedAudio, sameRecombee, sameDb, excludedIds,
                targetCount, DEFAULT_MAX_PER_ARTIST, DEFAULT_MAX_PER_ALBUM));
        if (selected.size() < targetCount) {
            selected.addAll(rankAndDiversify(
                    seedSong, seedAudio, otherRecombee, otherDb, mergeExcludes(excludedIds, selected),
                    targetCount - selected.size(), DEFAULT_MAX_PER_ARTIST, DEFAULT_MAX_PER_ALBUM));
        }
        return selected;
    }

    /** True when both languages are non-blank and match (case-insensitive, trimmed). */
    public static boolean matchesLanguage(String seedLanguage, String candidateLanguage) {
        String seedNorm = getNormalizedKey(seedLanguage);
        String candNorm = getNormalizedKey(candidateLanguage);
        return seedNorm != null && seedNorm.equals(candNorm);
    }

    private static boolean hasLanguage(Song seedSong) {
        return seedSong != null && getNormalizedKey(seedSong.getLanguage()) != null;
    }

    private static void partitionDtosByLanguage(
            List<SongDto> items, String seedLang, List<SongDto> same, List<SongDto> other) {
        if (items == null) return;
        for (SongDto dto : items) {
            if (dto == null) continue;
            if (matchesLanguage(seedLang, dto.language())) same.add(dto);
            else other.add(dto);
        }
    }

    private static void partitionEntitiesByLanguage(
            List<Song> items, String seedLang, List<Song> same, List<Song> other) {
        if (items == null) return;
        for (Song s : items) {
            if (s == null) continue;
            if (matchesLanguage(seedLang, s.getLanguage())) same.add(s);
            else other.add(s);
        }
    }

    private static Set<String> mergeExcludes(Set<String> base, List<SongDto> picked) {
        Set<String> merged = new HashSet<>();
        if (base != null) merged.addAll(base);
        if (picked != null) {
            for (SongDto dto : picked) {
                if (dto != null && dto.id() != null) merged.add(dto.id().trim());
            }
        }
        return merged;
    }

    /**
     * Ek "nakli" seed gaana banata hai jisme sirf genres hain (DB me kabhi save nahi hota).
     * Naye user (cold start) ke liye: onboarding me genres chune par history nahi hai - to candidates ko
     * sirf popularity nahi, un genres se milan ke hisaab se points milte hain.
     */
    /** Kya ye {@link #genreSeed(List)} se bana nakli seed hai? (id nahi, sirf genres) */
    public static boolean isGenreSeed(Song seed) {
        return seed != null && seed.getId() == null && seed.getTitle() == null && seed.getGenre() != null;
    }

    public static Song genreSeed(List<String> genres) {
        if (genres == null || genres.isEmpty()) return null;
        String joined = String.join(",", genres);
        if (joined.isBlank()) return null;
        Song seed = new Song();
        seed.setGenre(joined);
        return seed;
    }

    /** "Pop, Rock" -> {pop, rock} (lowercase, saaf). */
    public static Set<String> parseGenreSet(String genreStr) {
        if (genreStr == null || genreStr.isBlank()) {
            return Collections.emptySet();
        }
        Set<String> set = new LinkedHashSet<>();
        for (String part : genreStr.split(",")) {
            String trimmed = part.trim().toLowerCase();
            if (!trimmed.isEmpty()) {
                set.add(trimmed);
            }
        }
        return set;
    }

    /** "A ft. B & C" -> {a, b, c}. */
    public static Set<String> parseArtistSet(String artistName) {
        if (artistName == null || artistName.isBlank()) {
            return Collections.emptySet();
        }
        Set<String> set = new LinkedHashSet<>();
        String[] parts = artistName.split("[,/&]|\\b(?:ft|feat)(?:\\.|\\b)");
        for (String part : parts) {
            String trimmed = part.trim().toLowerCase().replaceAll("^[.\\s]+|[.\\s]+$", "");
            if (!trimmed.isEmpty()) {
                set.add(trimmed);
            }
        }
        return set;
    }

    /**
     * Ek candidate ke kul points (class doc me poora hisaab). Genre, mood aur language ko
     * same artist hone se zyada importance milti hai.
     */
    /** Bina awaaz ke seed wala shortcut. */
    public double scoreCandidate(SongDto candidate, Song seedSong, Integer recombeeRank) {
        return scoreCandidate(candidate, seedSong, null, recombeeRank);
    }

    public double scoreCandidate(SongDto candidate, Song seedSong, AudioProfile seedAudio, Integer recombeeRank) {
        double score = 0.0;

        // Seed gaana nahi hai (jaise user feed) - sirf Recombee rank aur popularity se points
        if (seedSong == null) {
            if (recombeeRank != null) {
                score += Math.max(10.0, 50.0 - (recombeeRank * 2.0));
            }
            score += computeStreamBoost(candidate.totalStreams());
            // Sirf awaaz wala seed (mood radio): gaana kaisa sunai deta hai yahi sabse important hai,
            // isliye awaaz ke points double (30 tak) taaki popularity (10 tak) se zyada rahein,
            // aur thoda random, taaki same mood pe har baar bilkul same queue na aaye.
            if (seedAudio != null && seedAudio.hasAny()) {
                score += AUDIO_ONLY_SEED_MULTIPLIER * 15.0
                        * (scoreAudioFeatures(candidate, seedAudio) / maxAudioScore(seedAudio));
                score += java.util.concurrent.ThreadLocalRandom.current().nextDouble(0.0, 3.0);
            }
            return score;
        }

        Set<String> seedGenres = parseGenreSet(seedSong.getGenre());
        Set<String> candGenres = parseGenreSet(candidate.genre());

        String seedLang = getNormalizedKey(seedSong.getLanguage());
        String candLang = getNormalizedKey(candidate.language());

        String seedAlbum = getNormalizedKey(seedSong.getAlbum());
        String candAlbum = getNormalizedKey(candidate.album());

        String seedCountry = getNormalizedKey(seedSong.getCountry());
        String candCountry = getNormalizedKey(candidate.country());

        // 1. Genre (sabse zyada, 40 tak)
        // - Saare genres same: 40
        // - Kuch genres same: 25 + 15 * Jaccard (Jaccard = common / kul alag genres, 0..1)
        // - Koi same nahi par ek doosre ke andar ("dance-pop" me "pop"): 20
        // Nakli genre seed me user ne kai genres chune hain - unme se KOI bhi mile to poore 40,
        // warna zyada genres chunne wale user ka nuksaan hota.
        boolean genreSeed = isGenreSeed(seedSong);
        if (!seedGenres.isEmpty() && !candGenres.isEmpty()) {
            if (seedGenres.equals(candGenres)
                    || (genreSeed && !Collections.disjoint(seedGenres, candGenres))) {
                score += 40.0;
            } else {
                Set<String> intersection = new HashSet<>(seedGenres);
                intersection.retainAll(candGenres);

                if (!intersection.isEmpty()) {
                    // Kuch genres common: 25 + (15 * Jaccard)
                    double jaccard = (double) intersection.size() / (seedGenres.size() + candGenres.size() - intersection.size());
                    score += 25.0 + (15.0 * jaccard);
                } else {
                    // Common nahi, par ek doosre ke andar hai ("dance-pop" me "pop", "bollywood romantic" me "romantic")
                    boolean subgenreMatch = false;
                    for (String sg : seedGenres) {
                        for (String cg : candGenres) {
                            if (sg.contains(cg) || cg.contains(sg)) {
                                subgenreMatch = true;
                                break;
                            }
                        }
                        if (subgenreMatch) break;
                    }
                    if (subgenreMatch) {
                        score += 20.0;
                    }
                }
            }
        }

        // 2. Same language: 20
        if (seedLang != null && candLang != null && seedLang.equals(candLang)) {
            score += 20.0;
        }

        // 3. Recombee ka order (30 tak): pehla = 30, 2-3 = 25, 4-7 = 20, baaki = 15.
        // Nakli genre seed pe aadha: naye user ka koi data nahi, to Recombee bas popular gaane deta hai -
        // ye user ke khud chune genres se zyada important nahi hone chahiye.
        if (recombeeRank != null) {
            double recombeeScore;
            if (recombeeRank == 0) recombeeScore = 30.0;
            else if (recombeeRank <= 2) recombeeScore = 25.0;
            else if (recombeeRank <= 6) recombeeScore = 20.0;
            else recombeeScore = 15.0;
            score += genreSeed ? recombeeScore / 2 : recombeeScore;
        }

        // 4. Artist (15 tak) - "A, B" / "A ft. B" jaise kai artists sambhalta hai.
        // Jaan-boojh ke kam rakha hai, taaki same artist genre + language + Recombee pe bhaari na pade.
        Set<String> seedArtists = parseArtistSet(seedSong.getArtistName());
        Set<String> candArtists = parseArtistSet(candidate.artistName());

        if (!seedArtists.isEmpty() && !candArtists.isEmpty()) {
            String seedPrimary = getPrimaryArtistKey(seedSong.getArtistName());
            String candPrimary = getPrimaryArtistKey(candidate.artistName());

            if (seedArtists.equals(candArtists)) {
                score += 15.0; // saare artists same
            } else if (seedPrimary.equals(candPrimary)) {
                score += 15.0; // main (pehla) artist same
            } else {
                Set<String> sharedArtists = new HashSet<>(seedArtists);
                sharedArtists.retainAll(candArtists);
                if (!sharedArtists.isEmpty()) {
                    score += 10.0; // koi ek saath wala / featured artist same
                } else {
                    boolean submatch = false;
                    for (String sa : seedArtists) {
                        for (String ca : candArtists) {
                            if (sa.contains(ca) || ca.contains(sa)) {
                                submatch = true;
                                break;
                            }
                        }
                        if (submatch) break;
                    }
                    if (submatch) {
                        score += 5.0;
                    }
                }
            }
        }

        // 5. Same album: 10
        if (seedAlbum != null && candAlbum != null && seedAlbum.equals(candAlbum)) {
            score += 10.0;
        }

        // 6. Same country: 5
        if (seedCountry != null && candCountry != null && seedCountry.equals(candCountry)) {
            score += 5.0;
        }

        // 7. Popularity (streams se, 10 tak)
        score += computeStreamBoost(candidate.totalStreams());

        // 8. Random 0-3 points ("jitter"): same seed pe har baar thodi alag queue bane
        double jitter = java.util.concurrent.ThreadLocalRandom.current().nextDouble(0.0, 3.0);
        score += jitter;

        // 9. Awaaz ki similarity: all 11 features normalized to max 15 pts
        if (seedAudio != null && seedAudio.hasAny()) {
            score += 15.0 * (scoreAudioFeatures(candidate, seedAudio) / maxAudioScore(seedAudio));
        }

        return score;
    }

    static final double TEMPO_WEIGHT = 3.0;
    static final double FEATURE_WEIGHT = 4.0;
    // Extended 7 audio feature weights (Phase 2 — total bonus max 10.0, core 4 stay 15.0)
    static final double ACOUSTICNESS_WEIGHT = 2.5;
    static final double INSTRUMENTALNESS_WEIGHT = 2.0;
    static final double SPEECHINESS_WEIGHT = 1.5;
    static final double LOUDNESS_WEIGHT = 1.5;
    static final double LIVENESS_WEIGHT = 1.0;
    static final double MODE_WEIGHT = 0.75;
    static final double KEY_WEIGHT = 0.75;
    /** Itne BPM ka fark ho to tempo ke 0 points. */
    static final double TEMPO_TOLERANCE = 40.0;
    /** Itna fark (0..1 scale pe) ho to us feature ke 0 points. */
    static final double FEATURE_TOLERANCE = 0.4;
    /** Speechiness tighter tolerance (rap vs sung vocals differ sharply). */
    static final double SPEECHINESS_TOLERANCE = 0.35;
    /** Loudness tolerance in dBFS. */
    static final double LOUDNESS_TOLERANCE = 10.0;
    /** Candidate ka feature pata na ho to aadhe points (na fayda, na nuksaan). */
    static final double UNKNOWN_CREDIT = 0.5;
    /** Sirf awaaz wala seed ho (mood radio) to awaaz ke points kitne guna. */
    static final double AUDIO_ONLY_SEED_MULTIPLIER = 2.0;

    /** Streams se popularity points (log curve, max 10). */
    private double computeStreamBoost(Long streams) {
        if (streams == null || streams <= 0) return 0.0;
        // log10 wala smooth curve: 10 -> 1.6, 100 -> 3.2, 1k -> 4.8, 10k -> 6.4, 1M -> 9.6, max 10.
        // Seedhe jumps (99 = 2 pts, 100 = 5 pts) nahi hote.
        double logStreams = Math.log10(streams + 1);
        return Math.min(10.0, logStreams * 1.6);
    }

    /**
     * Candidate seed jaisa kitna sunai deta hai (all 11 features):
     * Core 4 (exact Phase 0/1 scale, max 15.0): tempo 3, energy 4, valence 4, danceability 4.
     * Extended 7 (Phase 2, only scored when present on seed, max +10.0):
     * acousticness 2.5, instrumentalness 2.0, speechiness 1.5, loudness 1.5, liveness 1.0, mode 0.75, key 0.75.
     * Seed ka feature na ho to skip; candidate ka na ho to aadhe points (neutral credit).
     */
    double scoreAudioFeatures(SongDto candidate, AudioProfile seed) {
        if (candidate == null || seed == null || !seed.hasAny()) return 0.0;
        double score = featureScore(seed.tempo(), candidate.tempo(), TEMPO_TOLERANCE, TEMPO_WEIGHT)
                + featureScore(seed.energy(), candidate.energy(), FEATURE_TOLERANCE, FEATURE_WEIGHT)
                + featureScore(seed.valence(), candidate.valence(), FEATURE_TOLERANCE, FEATURE_WEIGHT)
                + featureScore(seed.danceability(), candidate.danceability(), FEATURE_TOLERANCE, FEATURE_WEIGHT);

        if (seed.hasExtended()) {
            score += featureScore(seed.acousticness(), candidate.acousticness(), FEATURE_TOLERANCE, ACOUSTICNESS_WEIGHT)
                    + featureScore(seed.instrumentalness(), candidate.instrumentalness(), FEATURE_TOLERANCE, INSTRUMENTALNESS_WEIGHT)
                    + featureScore(seed.speechiness(), candidate.speechiness(), SPEECHINESS_TOLERANCE, SPEECHINESS_WEIGHT)
                    + featureScore(seed.loudness(), candidate.loudness(), LOUDNESS_TOLERANCE, LOUDNESS_WEIGHT)
                    + featureScore(seed.liveness(), candidate.liveness(), FEATURE_TOLERANCE, LIVENESS_WEIGHT)
                    + modeScore(seed.mode(), candidate.mode())
                    + keyScore(seed.key(), candidate.key());
        }
        return score;
    }

    /** Normalization denominator: exact sum of non-null seed feature weights (avoids div-by-zero). */
    static double maxAudioScore(AudioProfile seed) {
        if (seed == null || !seed.hasAny()) return 1.0;
        double max = 0.0;
        if (seed.tempo() != null) max += TEMPO_WEIGHT;
        if (seed.energy() != null) max += FEATURE_WEIGHT;
        if (seed.valence() != null) max += FEATURE_WEIGHT;
        if (seed.danceability() != null) max += FEATURE_WEIGHT;
        if (seed.acousticness() != null) max += ACOUSTICNESS_WEIGHT;
        if (seed.instrumentalness() != null) max += INSTRUMENTALNESS_WEIGHT;
        if (seed.speechiness() != null) max += SPEECHINESS_WEIGHT;
        if (seed.loudness() != null) max += LOUDNESS_WEIGHT;
        if (seed.liveness() != null) max += LIVENESS_WEIGHT;
        if (seed.mode() != null) max += MODE_WEIGHT;
        if (seed.key() != null) max += KEY_WEIGHT;
        return max > 0.0 ? max : 1.0;
    }

    /** Ek feature ke points: weight * (1 - fark/tolerance), 0 se kam nahi; candidate ka value na ho to aadha weight. */
    private static double featureScore(Double seedValue, Double candValue, double tolerance, double weight) {
        if (seedValue == null) return 0.0;
        if (candValue == null) return weight * UNKNOWN_CREDIT;
        double similarity = Math.max(0.0, 1.0 - Math.abs(seedValue - candValue) / tolerance);
        return weight * similarity;
    }

    /** Mode match: major(1) vs minor(0). */
    private static double modeScore(Integer seedMode, Integer candMode) {
        if (seedMode == null) return 0.0;
        if (candMode == null) return MODE_WEIGHT * UNKNOWN_CREDIT;
        return seedMode.equals(candMode) ? MODE_WEIGHT : 0.0;
    }

    /** Pitch-class harmonic compatibility (same key = 1.0, adjacent semitone or fifth = 0.6). */
    private static double keyScore(Integer seedKey, Integer candKey) {
        if (seedKey == null) return 0.0;
        if (candKey == null) return KEY_WEIGHT * UNKNOWN_CREDIT;
        int diff = Math.abs(Math.floorMod(seedKey, 12) - Math.floorMod(candKey, 12));
        int circ = Math.min(diff, 12 - diff);
        if (circ == 0) return KEY_WEIGHT;
        if (circ == 1 || circ == 5) return KEY_WEIGHT * 0.6;
        return 0.0;
    }

    /**
     * Queue / Radio ke liye MMR (Maximal Marginal Relevance) reranking + collaborator-aware
     * artist cooldown window + seed-artist cap + album cap.
     *
     * Goal: seed gaane ke VIBE/SOUND/GENRE se match karne wale alag-alag artists ke gaane,
     * kabhi back-to-back same artist ya same album nahi (duet/collab loopholes bhi band).
     */
    public List<SongDto> rankQueueWithMmr(
            Song seedSong,
            AudioProfile seedAudio,
            List<SongDto> recombeeCandidates,
            List<Song> dbCandidates,
            Set<String> excludedIds,
            int targetCount) {
        return rankQueueWithMmr(seedSong, seedAudio, recombeeCandidates, dbCandidates, excludedIds, targetCount, null, null);
    }

    /**
     * Phase 2 overload: adds cross-batch artist cooldown from {@code sessionTaste}
     * and temporary skip-artist penalties from both {@code sessionTaste} and {@code userTaste}.
     * When {@code seedSong} has a language, strictly fills from same-language tracks first and
     * only uses other languages if same-language candidates are insufficient.
     */
    public List<SongDto> rankQueueWithMmr(
            Song seedSong,
            AudioProfile seedAudio,
            List<SongDto> recombeeCandidates,
            List<Song> dbCandidates,
            Set<String> excludedIds,
            int targetCount,
            SessionTaste sessionTaste,
            UserTaste userTaste) {

        if (targetCount <= 0) {
            return List.of();
        }
        if (!hasLanguage(seedSong)) {
            return rankQueueWithMmrSingleTier(seedSong, seedAudio, recombeeCandidates, dbCandidates,
                    excludedIds, targetCount, sessionTaste, userTaste);
        }

        String seedLang = seedSong.getLanguage();
        List<SongDto> sameRecombee = new ArrayList<>();
        List<SongDto> otherRecombee = new ArrayList<>();
        partitionDtosByLanguage(recombeeCandidates, seedLang, sameRecombee, otherRecombee);

        List<Song> sameDb = new ArrayList<>();
        List<Song> otherDb = new ArrayList<>();
        partitionEntitiesByLanguage(dbCandidates, seedLang, sameDb, otherDb);

        List<SongDto> selected = new ArrayList<>(rankQueueWithMmrSingleTier(
                seedSong, seedAudio, sameRecombee, sameDb,
                excludedIds, targetCount, sessionTaste, userTaste));
        if (selected.size() < targetCount) {
            selected.addAll(rankQueueWithMmrSingleTier(
                    seedSong, seedAudio, otherRecombee, otherDb,
                    mergeExcludes(excludedIds, selected), targetCount - selected.size(),
                    sessionTaste, userTaste));
        }
        return selected;
    }

    private List<SongDto> rankQueueWithMmrSingleTier(
            Song seedSong,
            AudioProfile seedAudio,
            List<SongDto> recombeeCandidates,
            List<Song> dbCandidates,
            Set<String> excludedIds,
            int targetCount,
            SessionTaste sessionTaste,
            UserTaste userTaste) {

        if (targetCount <= 0) {
            return List.of();
        }

        Set<String> excludes = new HashSet<>();
        if (excludedIds != null) {
            for (String ex : excludedIds) {
                if (ex != null && !ex.isBlank()) excludes.add(ex.trim());
            }
        }
        if (seedSong != null && seedSong.getId() != null) {
            excludes.add(seedSong.getId().trim());
        }

        Map<String, Integer> recombeeRankMap = new HashMap<>();
        Map<String, SongDto> candidatePool = new LinkedHashMap<>();

        if (recombeeCandidates != null) {
            for (int i = 0; i < recombeeCandidates.size(); i++) {
                SongDto dto = recombeeCandidates.get(i);
                if (dto != null && dto.id() != null && !excludes.contains(dto.id())) {
                    if (dto.status() == null || dto.status() == StatusEnum.ACTIVE) {
                        recombeeRankMap.putIfAbsent(dto.id(), i);
                        candidatePool.putIfAbsent(dto.id(), dto);
                    }
                }
            }
        }

        if (dbCandidates != null) {
            for (Song s : dbCandidates) {
                if (s != null && s.getId() != null && !excludes.contains(s.getId())) {
                    if (s.getStatus() == null || s.getStatus() == StatusEnum.ACTIVE) {
                        candidatePool.putIfAbsent(s.getId(), SongDto.fromEntity(s));
                    }
                }
            }
        }

        if (candidatePool.isEmpty()) {
            return List.of();
        }

        // Precompute relevance scores + normalized metadata
        List<ScoredCandidate> remaining = new ArrayList<>(candidatePool.size());
        Map<String, Set<String>> artistCache = new HashMap<>();
        Map<String, Set<String>> genreCache = new HashMap<>();
        Map<String, String> albumCache = new HashMap<>();
        double maxRel = 1.0;

        for (SongDto candidate : candidatePool.values()) {
            double score = scoreQueueCandidate(candidate, seedSong, seedAudio, recombeeRankMap.get(candidate.id()));
            score -= skipArtistPenalty(candidate.artistName(), sessionTaste, userTaste);
            remaining.add(new ScoredCandidate(candidate, score));
            if (score > maxRel) maxRel = score;
            artistCache.put(candidate.id(), parseArtistSet(candidate.artistName()));
            genreCache.put(candidate.id(), parseGenreSet(candidate.genre()));
            albumCache.put(candidate.id(), getNormalizedKey(candidate.album()));
        }

        // Highest relevance first (with small jitter already baked in)
        remaining.sort((a, b) -> Double.compare(b.score(), a.score()));

        Set<String> seedArtists = seedSong != null ? parseArtistSet(seedSong.getArtistName()) : Collections.emptySet();
        String seedAlbum = seedSong != null ? getNormalizedKey(seedSong.getAlbum()) : null;

        // Track every artist token's last queued position (seed song treated as pos -1)
        Map<String, Integer> lastArtistPos = new HashMap<>();
        for (String sa : seedArtists) {
            lastArtistPos.put(sa, -1);
        }
        // Cross-batch cooldown from live Redis session (most recent artists sit at -1, -2, -3)
        if (sessionTaste != null && sessionTaste.recentArtists() != null) {
            int offset = 0;
            for (String ra : sessionTaste.recentArtists()) {
                if (ra == null || ra.isBlank()) continue;
                String key = ra.trim().toLowerCase();
                if (!lastArtistPos.containsKey(key)) {
                    lastArtistPos.put(key, -(offset + 1));
                    offset++;
                    if (offset >= 3) break;
                }
            }
        }
        Map<String, Integer> artistCounts = new HashMap<>();
        Map<String, Integer> albumCounts = new HashMap<>();
        if (seedAlbum != null) {
            albumCounts.put(seedAlbum, 1); // avoid immediately queueing another track from the same album
        }

        List<SongDto> selected = new ArrayList<>(Math.min(targetCount, remaining.size()));
        int[] seedArtistSelected = {0};

        // Pass 1: Strict MMR + cooldown W=3 + seed cap 1 + artist cap 2 + album cap 1
        pickWithMmr(remaining, selected, targetCount, maxRel, seedArtists,
                lastArtistPos, artistCounts, albumCounts, seedArtistSelected,
                artistCache, genreCache, albumCache,
                /* cooldown */ 3, /* seedCap */ 1, /* maxPerArtist */ 2, /* maxPerAlbum */ 1, /* lambda */ 0.72);

        // Pass 2: Relax cooldown to W=1 (still no back-to-back same artist) if pool didn't fill targetCount
        if (selected.size() < targetCount && !remaining.isEmpty()) {
            pickWithMmr(remaining, selected, targetCount, maxRel, seedArtists,
                    lastArtistPos, artistCounts, albumCounts, seedArtistSelected,
                    artistCache, genreCache, albumCache,
                    /* cooldown */ 1, /* seedCap */ 2, /* maxPerArtist */ 3, /* maxPerAlbum */ 2, /* lambda */ 0.75);
        }

        // Pass 3: Tiny catalog fallback - pick highest remaining relevance scores
        while (selected.size() < targetCount && !remaining.isEmpty()) {
            selected.add(remaining.remove(0).song());
        }

        return selected;
    }

    private void pickWithMmr(
            List<ScoredCandidate> remaining,
            List<SongDto> selected,
            int targetCount,
            double maxRel,
            Set<String> seedArtists,
            Map<String, Integer> lastArtistPos,
            Map<String, Integer> artistCounts,
            Map<String, Integer> albumCounts,
            int[] seedArtistSelected,
            Map<String, Set<String>> artistCache,
            Map<String, Set<String>> genreCache,
            Map<String, String> albumCache,
            int cooldownWindow,
            int seedArtistCap,
            int maxPerArtist,
            int maxPerAlbum,
            double lambda) {

        while (selected.size() < targetCount && !remaining.isEmpty()) {
            int currentPos = selected.size();
            int bestIdx = -1;
            double bestMmr = Double.NEGATIVE_INFINITY;

            for (int i = 0; i < remaining.size(); i++) {
                ScoredCandidate sc = remaining.get(i);
                SongDto cand = sc.song();
                Set<String> candArtists = artistCache.getOrDefault(cand.id(), Collections.emptySet());
                String candAlbum = albumCache.get(cand.id());

                // Check seed-artist cap
                boolean sharesSeedArtist = !seedArtists.isEmpty() && !Collections.disjoint(seedArtists, candArtists);
                if (sharesSeedArtist && seedArtistSelected[0] >= seedArtistCap) {
                    continue;
                }

                // Check collaborator-aware artist cooldown & total count cap
                boolean blockedByArtist = false;
                for (String a : candArtists) {
                    Integer lastPos = lastArtistPos.get(a);
                    if (lastPos != null && (currentPos - lastPos) <= cooldownWindow) {
                        blockedByArtist = true;
                        break;
                    }
                    if (artistCounts.getOrDefault(a, 0) >= maxPerArtist) {
                        blockedByArtist = true;
                        break;
                    }
                }
                if (blockedByArtist) {
                    continue;
                }

                // Check album cap
                if (candAlbum != null && albumCounts.getOrDefault(candAlbum, 0) >= maxPerAlbum) {
                    continue;
                }

                // Compute MMR = lambda * normalizedRelevance - (1 - lambda) * maxSimilarityToAlreadySelected
                double normRel = maxRel > 0 ? sc.score() / maxRel : 0.0;
                double maxSim = 0.0;
                for (SongDto picked : selected) {
                    double sim = pairSimilarity(cand, picked, artistCache, genreCache, albumCache);
                    if (sim > maxSim) maxSim = sim;
                }
                double mmr = lambda * normRel - (1.0 - lambda) * maxSim;

                if (mmr > bestMmr) {
                    bestMmr = mmr;
                    bestIdx = i;
                }
            }

            if (bestIdx == -1) {
                break; // No eligible candidate left under this pass's constraints
            }

            SongDto chosen = remaining.remove(bestIdx).song();
            selected.add(chosen);

            Set<String> chosenArtists = artistCache.getOrDefault(chosen.id(), Collections.emptySet());
            for (String a : chosenArtists) {
                lastArtistPos.put(a, currentPos);
                artistCounts.put(a, artistCounts.getOrDefault(a, 0) + 1);
            }
            if (!seedArtists.isEmpty() && !Collections.disjoint(seedArtists, chosenArtists)) {
                seedArtistSelected[0]++;
            }
            String chosenAlbum = albumCache.get(chosen.id());
            if (chosenAlbum != null) {
                albumCounts.put(chosenAlbum, albumCounts.getOrDefault(chosenAlbum, 0) + 1);
            }
        }
    }

    /** Pairwise similarity (0..1) between candidate and an already-queued song for MMR diversity penalty. */
    private double pairSimilarity(
            SongDto a,
            SongDto b,
            Map<String, Set<String>> artistCache,
            Map<String, Set<String>> genreCache,
            Map<String, String> albumCache) {
        double sim = 0.0;
        Set<String> aArtists = artistCache.getOrDefault(a.id(), Collections.emptySet());
        Set<String> bArtists = artistCache.getOrDefault(b.id(), Collections.emptySet());
        if (!aArtists.isEmpty() && !bArtists.isEmpty() && !Collections.disjoint(aArtists, bArtists)) {
            sim += 0.65;
        }
        String aAlbum = albumCache.get(a.id());
        String bAlbum = albumCache.get(b.id());
        if (aAlbum != null && aAlbum.equals(bAlbum)) {
            sim += 0.50;
        }
        Set<String> aGenres = genreCache.getOrDefault(a.id(), Collections.emptySet());
        Set<String> bGenres = genreCache.getOrDefault(b.id(), Collections.emptySet());
        if (!aGenres.isEmpty() && !bGenres.isEmpty()) {
            Set<String> inter = new HashSet<>(aGenres);
            inter.retainAll(bGenres);
            if (!inter.isEmpty()) {
                Set<String> union = new HashSet<>(aGenres);
                union.addAll(bGenres);
                sim += 0.35 * ((double) inter.size() / union.size());
            }
        }
        AudioProfile profA = AudioProfile.of(a);
        if (profA != null) {
            sim += 0.25 * (scoreAudioFeatures(b, profA) / maxAudioScore(profA));
        }
        return Math.min(1.0, sim);
    }

    /** Temporary penalty for artists fast-skipped or disliked recently (live Redis session + UserTaste). */
    static double skipArtistPenalty(String artistName, SessionTaste sessionTaste, UserTaste userTaste) {
        Set<String> artists = parseArtistSet(artistName);
        if (artists.isEmpty()) return 0.0;
        double penalty = 0.0;
        if (sessionTaste != null && sessionTaste.skippedArtists() != null && !sessionTaste.skippedArtists().isEmpty()) {
            for (String a : artists) {
                Double w = sessionTaste.skippedArtists().get(a);
                if (w != null && w > 0.0) penalty += 6.0 * Math.min(3.0, w);
            }
        }
        if (userTaste != null && userTaste.skippedArtists() != null && !userTaste.skippedArtists().isEmpty()) {
            for (String a : artists) {
                Double w = userTaste.skippedArtists().get(a);
                if (w != null && w > 0.0) penalty += 3.0 * Math.min(3.0, w);
            }
        }
        return Math.min(24.0, penalty);
    }

    /**
     * Phase 2 personalization reranker for home "Made for you" feeds:
     * boosts favourite artists ({@code artist_weights}), penalizes skipped artists,
     * and nudges tracks closer to the listener's {@code audio_centroid} (keeping input diversity).
     */
    public List<SongDto> applyTasteAdjustments(List<SongDto> candidates, UserTaste userTaste, SessionTaste sessionTaste) {
        if (candidates == null || candidates.isEmpty()) return List.of();
        if (userTaste == null && sessionTaste == null) return candidates;

        AudioProfile centroid = userTaste != null ? userTaste.centroidProfile() : null;
        double maxCentroid = maxAudioScore(centroid);
        Map<String, Double> favArtists = userTaste != null && userTaste.artistWeights() != null
                ? userTaste.artistWeights() : Map.of();

        List<ScoredCandidate> scored = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            SongDto dto = candidates.get(i);
            double base = Math.max(0.0, 20.0 - (i * 0.5));
            double artistBoost = 0.0;
            for (String a : parseArtistSet(dto.artistName())) {
                Double w = favArtists.get(a);
                if (w != null && w > 0.0) {
                    artistBoost = Math.max(artistBoost, Math.min(12.0, Math.log1p(w) * 5.0));
                }
            }
            double audioBoost = (centroid != null && centroid.hasAny())
                    ? 10.0 * (scoreAudioFeatures(dto, centroid) / maxCentroid)
                    : 0.0;
            double penalty = skipArtistPenalty(dto.artistName(), sessionTaste, userTaste);
            scored.add(new ScoredCandidate(dto, base + artistBoost + audioBoost - penalty));
        }
        scored.sort((a, b) -> Double.compare(b.score(), a.score()));
        return scored.stream().map(ScoredCandidate::song).toList();
    }

    /**
     * Queue candidate score: sound/audio (35) + genre (25) + Recombee co-listen (20)
     * + language (15) + artist (5, intentionally small!) + popularity (5) + jitter (4). Album = 0.
     */
    double scoreQueueCandidate(SongDto candidate, Song seedSong, AudioProfile seedAudio, Integer recombeeRank) {
        double score = 0.0;

        // 1. Recombee collaborative signal (max 20 pts)
        if (recombeeRank != null) {
            score += Math.max(4.0, 20.0 - (recombeeRank * 1.0));
        }

        // 2. Popularity boost (log10 streams, max 5 pts)
        score += computeStreamBoost(candidate.totalStreams()) * 0.5;

        // 3. Freshness jitter (0..4 pts)
        score += java.util.concurrent.ThreadLocalRandom.current().nextDouble(0.0, 4.0);

        if (seedSong == null) {
            if (seedAudio != null && seedAudio.hasAny()) {
                score += 35.0 * (scoreAudioFeatures(candidate, seedAudio) / maxAudioScore(seedAudio));
            }
            return score;
        }

        // 4. Audio similarity (max 35 pts - strongest vibe signal, normalized for 4 or 11 features!)
        if (seedAudio != null && seedAudio.hasAny()) {
            score += 35.0 * (scoreAudioFeatures(candidate, seedAudio) / maxAudioScore(seedAudio));
        }

        // 5. Genre overlap (max 30 pts - weighed higher than language!)
        boolean genreMatched = false;
        Set<String> seedGenres = parseGenreSet(seedSong.getGenre());
        Set<String> candGenres = parseGenreSet(candidate.genre());
        if (!seedGenres.isEmpty() && !candGenres.isEmpty()) {
            if (seedGenres.equals(candGenres)) {
                score += 30.0;
                genreMatched = true;
            } else {
                Set<String> inter = new HashSet<>(seedGenres);
                inter.retainAll(candGenres);
                if (!inter.isEmpty()) {
                    Set<String> union = new HashSet<>(seedGenres);
                    union.addAll(candGenres);
                    score += 18.0 + 12.0 * ((double) inter.size() / union.size());
                    genreMatched = true;
                } else {
                    boolean submatch = false;
                    for (String sg : seedGenres) {
                        for (String cg : candGenres) {
                            if (sg.contains(cg) || cg.contains(sg)) {
                                submatch = true;
                                break;
                            }
                        }
                        if (submatch) break;
                    }
                    if (submatch) {
                        score += 14.0;
                        genreMatched = true;
                    }
                }
            }
        }

        // 6. Language match (12 pts - lower than genre)
        boolean langMatched = false;
        String seedLang = getNormalizedKey(seedSong.getLanguage());
        String candLang = getNormalizedKey(candidate.language());
        if (seedLang != null && candLang != null && seedLang.equals(candLang)) {
            score += 12.0;
            langMatched = true;
        }

        // 6b. Genre + Language synergy bonus (+10 pts when BOTH match)
        if (genreMatched && langMatched) {
            score += 10.0;
        }

        // 7. Artist overlap (small 5 pts bonus - prevents clustering!)
        Set<String> seedArtists = parseArtistSet(seedSong.getArtistName());
        Set<String> candArtists = parseArtistSet(candidate.artistName());
        if (!seedArtists.isEmpty() && !candArtists.isEmpty() && !Collections.disjoint(seedArtists, candArtists)) {
            score += 5.0;
        }

        return score;
    }

    /**
     * "Similar songs" shelf ke liye alag sound-first + artist/album affinity ranking
     * (Radio queue se bilkul alag strategy - popularity ya Recombee radio order bias nahi).
     */
    public List<SongDto> rankSimilarSongs(
            Song seedSong,
            AudioProfile seedAudio,
            List<Song> dbCandidates,
            Set<String> excludedIds,
            int targetCount) {
        if (seedSong == null || dbCandidates == null || dbCandidates.isEmpty() || targetCount <= 0) {
            return List.of();
        }
        if (!hasLanguage(seedSong)) {
            return rankSimilarSongsSingleTier(seedSong, seedAudio, dbCandidates, excludedIds, targetCount);
        }

        List<Song> sameDb = new ArrayList<>();
        List<Song> otherDb = new ArrayList<>();
        partitionEntitiesByLanguage(dbCandidates, seedSong.getLanguage(), sameDb, otherDb);

        List<SongDto> selected = new ArrayList<>(rankSimilarSongsSingleTier(
                seedSong, seedAudio, sameDb, excludedIds, targetCount));
        if (selected.size() < targetCount) {
            selected.addAll(rankSimilarSongsSingleTier(
                    seedSong, seedAudio, otherDb, mergeExcludes(excludedIds, selected),
                    targetCount - selected.size()));
        }
        return selected;
    }

    private List<SongDto> rankSimilarSongsSingleTier(
            Song seedSong,
            AudioProfile seedAudio,
            List<Song> dbCandidates,
            Set<String> excludedIds,
            int targetCount) {
        if (seedSong == null || dbCandidates == null || dbCandidates.isEmpty() || targetCount <= 0) {
            return List.of();
        }

        Set<String> excludes = new HashSet<>();
        if (excludedIds != null) {
            for (String ex : excludedIds) {
                if (ex != null && !ex.isBlank()) excludes.add(ex.trim());
            }
        }
        if (seedSong.getId() != null) {
            excludes.add(seedSong.getId().trim());
        }

        Map<String, SongDto> candidatePool = new LinkedHashMap<>();
        for (Song s : dbCandidates) {
            if (s != null && s.getId() != null && !excludes.contains(s.getId())) {
                if (s.getStatus() == null || s.getStatus() == StatusEnum.ACTIVE) {
                    candidatePool.putIfAbsent(s.getId(), SongDto.fromEntity(s));
                }
            }
        }
        if (candidatePool.isEmpty()) {
            return List.of();
        }

        List<ScoredCandidate> scored = new ArrayList<>(candidatePool.size());
        for (SongDto candidate : candidatePool.values()) {
            double score = scoreSimilarCandidate(candidate, seedSong, seedAudio);
            scored.add(new ScoredCandidate(candidate, score));
        }
        scored.sort((a, b) -> Double.compare(b.score(), a.score()));

        List<SongDto> selected = new ArrayList<>(Math.min(targetCount, scored.size()));
        List<ScoredCandidate> deferred = new ArrayList<>();
        Map<String, Integer> artistCount = new HashMap<>();
        Map<String, Integer> albumCount = new HashMap<>();

        for (ScoredCandidate sc : scored) {
            if (selected.size() >= targetCount) break;
            String artistKey = getPrimaryArtistKey(sc.song().artistName());
            String albumKey = getNormalizedKey(sc.song().album());
            int aCount = artistCount.getOrDefault(artistKey, 0);
            int alCount = albumKey != null ? albumCount.getOrDefault(albumKey, 0) : 0;

            if (aCount < DEFAULT_MAX_PER_ARTIST && (albumKey == null || alCount < DEFAULT_MAX_PER_ALBUM)) {
                selected.add(sc.song());
                artistCount.put(artistKey, aCount + 1);
                if (albumKey != null) albumCount.put(albumKey, alCount + 1);
            } else {
                deferred.add(sc);
            }
        }
        for (ScoredCandidate sc : deferred) {
            if (selected.size() >= targetCount) break;
            selected.add(sc.song());
        }
        return selected;
    }

    /** Sound-first similarity score: audio features (45) + artist (25) + genre (20) + album (15) + language (10). */
    double scoreSimilarCandidate(SongDto candidate, Song seedSong, AudioProfile seedAudio) {
        double score = 0.0;

        // 1. Acoustic similarity (normalized -> max 45 pts across 4 or 11 features)
        if (seedAudio != null && seedAudio.hasAny()) {
            score += 45.0 * (scoreAudioFeatures(candidate, seedAudio) / maxAudioScore(seedAudio));
        }

        // 2. Artist / collaborator overlap (max 25 pts)
        Set<String> seedArtists = parseArtistSet(seedSong.getArtistName());
        Set<String> candArtists = parseArtistSet(candidate.artistName());
        if (!seedArtists.isEmpty() && !candArtists.isEmpty()) {
            if (!Collections.disjoint(seedArtists, candArtists)) {
                score += 25.0;
            } else {
                boolean submatch = false;
                for (String sa : seedArtists) {
                    for (String ca : candArtists) {
                        if (sa.contains(ca) || ca.contains(sa)) {
                            submatch = true;
                            break;
                        }
                    }
                    if (submatch) break;
                }
                if (submatch) score += 12.0;
            }
        }

        // 3. Genre overlap (max 20 pts)
        Set<String> seedGenres = parseGenreSet(seedSong.getGenre());
        Set<String> candGenres = parseGenreSet(candidate.genre());
        if (!seedGenres.isEmpty() && !candGenres.isEmpty()) {
            if (seedGenres.equals(candGenres)) {
                score += 20.0;
            } else if (!Collections.disjoint(seedGenres, candGenres)) {
                score += 14.0;
            }
        }

        // 4. Same album (15 pts)
        String seedAlbum = getNormalizedKey(seedSong.getAlbum());
        String candAlbum = getNormalizedKey(candidate.album());
        if (seedAlbum != null && candAlbum != null && seedAlbum.equals(candAlbum)) {
            score += 15.0;
        }

        // 5. Same language (10 pts)
        String seedLang = getNormalizedKey(seedSong.getLanguage());
        String candLang = getNormalizedKey(candidate.language());
        if (seedLang != null && candLang != null && seedLang.equals(candLang)) {
            score += 10.0;
        }

        return score;
    }

    /** Main (pehle) artist ka saaf naam - diversity limit isi pe lagti hai. */
    public static String getPrimaryArtistKey(String artistName) {
        if (artistName == null || artistName.isBlank()) return "unknown";
        String cleaned = artistName.trim().toLowerCase();
        // Comma, slash, &, ya "ft." / "feat." pe tod ke pehla (main) artist lo
        String[] parts = cleaned.split("[,/&]|\\b(?:ft|feat)(?:\\.|\\b)");
        if (parts.length > 0 && !parts[0].isBlank()) {
            return parts[0].replaceAll("^[.\\s]+|[.\\s]+$", "").trim();
        }
        return cleaned;
    }

    /** Lowercase + trim (null safe). */
    private static String getNormalizedKey(String str) {
        if (str == null || str.isBlank()) return null;
        return str.trim().toLowerCase();
    }
}

