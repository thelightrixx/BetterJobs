package de.lightrixx.betterjobs.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class RewardTest {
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
