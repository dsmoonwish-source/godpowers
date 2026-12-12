package dev.godpowers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Effect state on the client. No client-only imports, so it is safe to load anywhere. */
public final class ClientFx {
    public record Ring(double x, double y, double z, int color, long start) {}
    record Aura(double x, double y, double z, long end) {}
    static int timeMode, timeOwner;
    static long shake;
    static final Map<Integer, Long> GODS = new HashMap<>();
    static final Map<Integer, Aura> AURAS = new HashMap<>();

    static boolean god;
    /** entity id -> time in ms when the effect expires */
    static final Map<Integer, Long> LASERS = new HashMap<>();
    static final Map<Integer, Long> HELD = new HashMap<>();
    static final List<Ring> RINGS = new ArrayList<>();

    public static void handle(FxPayload fx) {
        long now = System.currentTimeMillis();
        switch (fx.kind()) {
            case FxPayload.GOD -> { if (fx.x() > 0) GODS.put(fx.id(), now + 1500); else GODS.remove(fx.id()); }
            // x = 1 starts or refreshes the effect, x = 0 ends it
            case FxPayload.LASER -> { if (fx.x() > 0) LASERS.put(fx.id(), now + 1500); else LASERS.remove(fx.id()); }
            case FxPayload.HOLD -> { if (fx.x() > 0) HELD.put(fx.id(), now + 1500); else HELD.remove(fx.id()); }
            case FxPayload.RING -> { RINGS.add(new Ring(fx.x(), fx.y(), fx.z(), fx.id(), now)); shake = now + 350; }
            case FxPayload.TIME -> { timeMode = fx.id(); timeOwner = (int) fx.x(); }
            case FxPayload.AURA -> AURAS.put(fx.id(), new Aura(fx.x(), fx.y(), fx.z(), now + 500));
            default -> {}
        }
    }

    static void clear() {
        god = false;
        LASERS.clear();
        HELD.clear();
        RINGS.clear();
        GODS.clear();
        AURAS.clear();
        timeMode = 0;
    }
}
