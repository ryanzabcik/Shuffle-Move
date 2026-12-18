package shuffle.test.fwk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

import shuffle.fwk.GradingMode;
import shuffle.fwk.config.manager.GradingModeManager;

public class GradingModeTest {

   @Test
   public void testEqualityByKeyAcrossInstances() {
      GradingMode defaultScore = GradingModeManager.DEFAULT_MODE;
      GradingMode loadedScore = new GradingMode(GradingModeManager.SCORE_KEY,
            "GOLD,SCORE,COMBOS,DISRUPTIONS,BLOCKS,PROGRESS,MOVE", false);
      assertEquals(defaultScore, loadedScore);
      assertEquals(defaultScore.hashCode(), loadedScore.hashCode());

      GradingMode early1 = new GradingMode("037MeowthEarlyGame", "500GOLD,RIGHTSIDE_GOLD_SCORE,-SCORE", true);
      GradingMode early2 = new GradingMode("037MeowthEarlyGame", "500GOLD,RIGHTSIDE_GOLD_SCORE,-SCORE", true);
      assertEquals(early1, early2);
      assertEquals(early1.hashCode(), early2.hashCode());

      Map<GradingMode, String> modeMap = new HashMap<GradingMode, String>();
      modeMap.put(early1, "MenuItemEarly");
      assertTrue(modeMap.containsKey(early2));
      assertEquals("MenuItemEarly", modeMap.get(early2));
   }

   @Test
   public void testInequalityForDifferentKeys() {
      GradingMode early = new GradingMode("037MeowthEarlyGame", "500GOLD,RIGHTSIDE_GOLD_SCORE,-SCORE", true);
      GradingMode end = new GradingMode("037MeowthEndGame",
            "GOLD,SCORE,COMBOS,DISRUPTIONS,BLOCKS,PROGRESS,MOVE", true);
      assertNotEquals(early, end);
      assertNotEquals(early, null);
      assertNotEquals(early, "037MeowthEarlyGame");
   }
}
