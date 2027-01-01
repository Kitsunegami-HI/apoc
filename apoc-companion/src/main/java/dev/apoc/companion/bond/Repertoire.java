package dev.apoc.companion.bond;

import java.util.List;

/** First choice, alternatives, and the pattern of a short in-world rehearsal. */
public record Repertoire(List<String> favourites, int beat, int pickup, int accent) {
    private static Repertoire part(int beat, int pickup, int accent, String... instruments) {
        return new Repertoire(List.of(instruments),beat,pickup,accent);
    }
    private static final Repertoire SHOP=part(5,0,8,"grand_piano","electronic_keyboard","trumpet","harpsichord");
    private static final Repertoire SHADOW=part(7,2,-8,"electric_bass","double_bass","viola","snare_drum");
    private static final Repertoire SNOW=part(8,4,-10,"cello","grand_piano","flute","concert_harp");
    private static final Repertoire SHRINE=part(7,1,-4,"shinobue","shakuhachi","kagura_suzu","concert_harp","pipe_organ");
    private static final Repertoire LOP=part(6,0,-3,"violin","celesta","oboe","glockenspiel","triangle");
    private static final Repertoire PUP=part(5,3,10,"drum_kit","electric_guitar","bass_drum","timpani","suspended_cymbal");
    private static final Repertoire CACHE=part(6,6,0,"acoustic_guitar","glockenspiel","tubular_bells","bassoon","celesta");
    private static final Repertoire OTHER=part(6,0,0);
    public static Repertoire of(Closeness role) {
        return switch (role) {
            case SENRYOU -> SHOP;
            case NEKOYASHIKI -> SHADOW;
            case KOTOBA -> SNOW;
            case KOSAKA_AKANE -> SHRINE;
            case UZUKI_AKARI -> LOP;
            case MAKINO_HARU -> PUP;
            case HAIBARA_YUI -> CACHE;
            default -> OTHER;
        };
    }
    public int preference(String kind) {
        int i=favourites.indexOf(kind);
        return i<0?0:6-i;
    }

    // The backing parts all use the leader's clock and root. Without a leader, play a two-phrase study.
    public record Note(int pitch,int strength,int ms) {}
    private static final int[] STEPS={0,2,4,7,9,12,14};
    private static final int[] MOTIF={0,2,4,3,5,4,2,-1,1,3,4,2,1,0,2,-1};
    private static final int[] ROOTS={0,0,5,7,9,5,7,0};
    private static final int[] KIT={0,4,3,4,1,4,3,5};
    public Note note(String kind,long elapsed,int key) {
        boolean backing=key>=0;
        int unit=backing?6:beat;
        if (elapsed<0 || elapsed%unit!=0) return null;
        int step=(int)(elapsed/unit%64), inBar=step%8;
        int root=(backing ? 48+Math.floorMod(key,12) : 48)+ROOTS[step/8];
        int volume=(backing?56:63)+accent+(inBar==0?11:inBar%2==0?4:-4);
        int duration=unit*43;
        int pitch;
        if (!backing && step>=60) {
            if (step>60) return null;
            return new Note(60,volume,unit*105);
        }
        switch (kind) {
            case "drum_kit" -> pitch=KIT[inBar];
            case "bass_drum","triangle","kagura_suzu","suspended_cymbal","snare_drum" -> {
                if (inBar%4!=(kind.equals("snare_drum")?2:0)) return null;
                pitch=step/8;
            }
            case "electric_bass","double_bass","cello","bassoon","timpani" -> {
                if (inBar%2!=0) return null;
                pitch=root-12+(inBar==4?7:inBar==6?2:0);
                duration=unit*80;
            }
            case "acoustic_guitar","electric_guitar","harpsichord" -> {
                if (inBar==3 || inBar==7) return null;
                pitch=root+(inBar==0?0:inBar==1?7:inBar==4?12:4);
            }
            default -> {
                int degree=MOTIF[(step+pickup)%16];
                if (degree<0 || backing && inBar%2==1) return null;
                pitch=root+STEPS[degree]+(kind.equals("celesta") || kind.equals("glockenspiel")?12:0);
                if (step>=32 && !backing) pitch=root+STEPS[6-degree];
            }
        }
        return new Note(pitch,Math.clamp(volume,32,96),duration);
    }
}
