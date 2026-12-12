package de.lightrixx.betterjobs.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class RewardTest {
    @Test void vorschauZaehltGanzeAktionenUndBeruecksichtigtLevelspruenge() {
        var miner = Reward.defaults("miner");
        assertEquals(new Reward.Advancement(3, 2, new BigDecimal("1.05")), miner.nextAdvancement(70).orElseThrow());
        var custom = new Reward(12, new BigDecimal("0.30"), new BigDecimal("0.03"));
        assertEquals(new Reward.Advancement(17, 3, new BigDecimal("0.36")), custom.nextAdvancement(100).orElseThrow());
        var fast = new Reward(600, BigDecimal.ONE, new BigDecimal("0.10"));
        assertEquals(new Reward.Advancement(1, 4, new BigDecimal("1.30")), fast.nextAdvancement(0).orElseThrow());
        assertEquals(50, fast.nextAdvancement(122499).orElseThrow().level());
        assertTrue(fast.nextAdvancement(122500).isEmpty());
        assertTrue(fast.nextAdvancement(Long.MAX_VALUE).isEmpty());
    }

    @Test void lohnSteigtErstNachAufstiegAuchInnerhalbEinerBuchung() {
        Reward miner = Reward.defaults("miner");
        assertEquals(1, Reward.level(99));
        assertEquals(2, Reward.level(100));
        assertEquals(200, Reward.remaining(100));
        assertEquals(3, Reward.level(300));
        assertEquals(new Reward.Gain(110, new BigDecimal("2.05")), miner.apply(90, 2));
        assertEquals(50, Reward.level(122500));
        assertEquals(0, Reward.remaining(Long.MAX_VALUE));
        assertEquals(new BigDecimal("3.45"), miner.wage(123000));
        assertThrows(ArithmeticException.class, () -> miner.apply(Long.MAX_VALUE, 1));
    }
}
