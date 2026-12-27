package shuffle.test.fwk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

import org.junit.Test;

import shuffle.fwk.GradingMode;
import shuffle.fwk.ShuffleController;
import shuffle.fwk.config.EntryType;
import shuffle.fwk.config.manager.GradingModeManager;
import shuffle.fwk.data.Board;
import shuffle.fwk.data.Species;
import shuffle.fwk.data.Stage;
import shuffle.fwk.data.simulation.SimulationResult;
import shuffle.fwk.data.simulation.util.NumberSpan;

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

   private static SimulationResult createResult(List<Integer> move, NumberSpan score, double gold) {
      NumberSpan zero = new NumberSpan(0);
      return new SimulationResult(move, new Board(), score, new NumberSpan(gold), zero, UUID.randomUUID(),
            zero, zero, zero, zero, zero, zero, 0L);
   }

   @Test
   public void testMeowthEndGameLastMoveAvoidsZeroScoreCoinMatch() {
      GradingMode end = new GradingMode("037MeowthEndGame",
            "GOLD,SCORE,COMBOS,DISRUPTIONS,BLOCKS,PROGRESS,MOVE", true);

      SimulationResult coinOnly = createResult(Arrays.asList(1, 1, 1, 2), new NumberSpan(0), 300);
      SimulationResult killNoCoin = createResult(Arrays.asList(2, 1, 2, 2), new NumberSpan(300), 0);
      SimulationResult killWithCoin = createResult(Arrays.asList(3, 1, 3, 2), new NumberSpan(250), 100);
      SimulationResult weakWithCoin = createResult(Arrays.asList(4, 1, 4, 2), new NumberSpan(120), 300);

      Comparator<SimulationResult> lastMoveMetric = end.getGradingMetric(1, 200);
      TreeSet<SimulationResult> ranked = new TreeSet<SimulationResult>(lastMoveMetric);
      ranked.addAll(Arrays.asList(coinOnly, killNoCoin, killWithCoin, weakWithCoin));

      // Among guaranteed kills (>= 200), higher gold wins; both beat non-killing and zero-score moves.
      assertEquals(Arrays.asList(3, 1, 3, 2), ranked.first().getMove());

      // Without a coin+kill option, pure damage kill beats 0-score coin match.
      TreeSet<SimulationResult> noCoinKillSet = new TreeSet<SimulationResult>(lastMoveMetric);
      noCoinKillSet.addAll(Arrays.asList(coinOnly, killNoCoin, weakWithCoin));
      assertEquals(Arrays.asList(2, 1, 2, 2), noCoinKillSet.first().getMove());

      // Guaranteed kill beats probabilistic kill (min < health <= avg) even with less gold.
      SimulationResult probabilisticKill = createResult(Arrays.asList(5, 1, 5, 2),
            new NumberSpan(100, 200, 0.75), 500);
      TreeSet<SimulationResult> guaranteeSet = new TreeSet<SimulationResult>(lastMoveMetric);
      guaranteeSet.addAll(Arrays.asList(probabilisticKill, killNoCoin));
      assertEquals(Arrays.asList(2, 1, 2, 2), guaranteeSet.first().getMove());
   }

   @Test
   public void testMeowthEndGameLastMoveNoKillAndZeroHealthFallback() {
      GradingMode end = new GradingMode("037MeowthEndGame",
            "GOLD,SCORE,COMBOS,DISRUPTIONS,BLOCKS,PROGRESS,MOVE", true);

      SimulationResult coinOnly = createResult(Arrays.asList(1, 1, 1, 2), new NumberSpan(0), 500);
      SimulationResult smallDamageCoin = createResult(Arrays.asList(2, 1, 2, 2), new NumberSpan(100), 300);
      SimulationResult bigDamageNoCoin = createResult(Arrays.asList(3, 1, 3, 2), new NumberSpan(500), 0);

      // When no move reaches remainingHealth (1160), avoid 0-score coin match and maximize score.
      TreeSet<SimulationResult> highHpRanked = new TreeSet<SimulationResult>(end.getGradingMetric(1, 1160));
      highHpRanked.addAll(Arrays.asList(coinOnly, smallDamageCoin, bigDamageNoCoin));
      assertEquals(Arrays.asList(3, 1, 3, 2), highHpRanked.first().getMove());

      // When remainingHealth is 0 (e.g. score slightly overestimated), still require score >= 1.
      TreeSet<SimulationResult> zeroHpRanked = new TreeSet<SimulationResult>(end.getGradingMetric(1, 0));
      zeroHpRanked.addAll(Arrays.asList(coinOnly, smallDamageCoin, bigDamageNoCoin));
      assertEquals(Arrays.asList(2, 1, 2, 2), zeroHpRanked.first().getMove());
   }

   @Test
   public void testMeowthEndGameTwoMovesLeftStillPrioritizesCoins() {
      GradingMode end = new GradingMode("037MeowthEndGame",
            "GOLD,SCORE,COMBOS,DISRUPTIONS,BLOCKS,PROGRESS,MOVE", true);

      SimulationResult coinOnly = createResult(Arrays.asList(1, 1, 1, 2), new NumberSpan(0), 300);
      SimulationResult killNoCoin = createResult(Arrays.asList(2, 1, 2, 2), new NumberSpan(400), 0);

      TreeSet<SimulationResult> twoMovesRanked = new TreeSet<SimulationResult>(end.getGradingMetric(2, 200));
      twoMovesRanked.addAll(Arrays.asList(coinOnly, killNoCoin));
      assertEquals(Arrays.asList(1, 1, 1, 2), twoMovesRanked.first().getMove());
   }

   @Test
   public void testShuffleModelMeowthEndGameOneMoveLeftAvoidsZeroScore() {
      ShuffleController controller = new ShuffleController();
      controller.getPreferencesManager().setEntry(EntryType.BOOLEAN, "AUTO_COMPUTE", false);
      controller.getPreferencesManager().setEntry(EntryType.INTEGER, "NUM_FEEDERS", 0);
      Stage stage037 = controller.getModel().getStageManager().getStageValue("037");
      controller.setCurrentStage(stage037);
      controller.loadDefaultGrid();

      GradingMode endGame = controller.getGradingModeManager().getGradingModeValue("037MeowthEndGame");
      controller.setGradingMode(endGame);

      Species sA = controller.getModel().getSpeciesManager().getSpeciesByName("Espurr");
      Species sB = controller.getModel().getSpeciesManager().getSpeciesByName("Audino");
      Species sC = controller.getModel().getSpeciesManager().getSpeciesByName("Pidgey");
      Species sD = controller.getModel().getSpeciesManager().getSpeciesByName("Happiny");
      Species coin = Species.COIN;

      Board b = controller.getModel().getBoard();
      Species[] palette = new Species[] { sA, sB, sC, sD };
      for (int r = 1; r <= Board.NUM_ROWS; r++) {
         for (int c = 1; c <= Board.NUM_COLS; c++) {
            int idx = ((r - 1) + (c - 1) * 2) % palette.length;
            b.setSpeciesAt(r, c, palette[idx]);
            b.setFrozenAt(r, c, false);
         }
      }
      // Put a 3-coin match on row 6 (bottom) via swapping (6,1) <-> (5,1): Coin at (5,1), (6,2), (6,3)
      b.setSpeciesAt(6, 1, sD);
      b.setSpeciesAt(5, 1, coin);
      b.setSpeciesAt(6, 2, coin);
      b.setSpeciesAt(6, 3, coin);
      // Put a Pokemon match on row 1 via swapping (1,1) <-> (2,1): sA at (2,1), (1,2), (1,3)
      b.setSpeciesAt(1, 1, sB);
      b.setSpeciesAt(1, 2, sA);
      b.setSpeciesAt(1, 3, sA);
      b.setSpeciesAt(1, 4, sC);
      b.setSpeciesAt(2, 1, sA);
      b.setSpeciesAt(2, 2, sC);
      b.setSpeciesAt(2, 3, sD);
      b.setSpeciesAt(2, 4, sB);
      controller.getModel().getBoardManager().setBoard(b);

      // With 1 move left, must NOT choose a 0-score coin match.
      controller.setCurrentScore(1000);
      controller.setRemainingMoves(1);
      controller.getModel().computeNow();
      long deadline = System.currentTimeMillis() + 15000L;
      while (controller.getModel().isProcessing() && System.currentTimeMillis() < deadline) {
         try {
            Thread.sleep(25);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            break;
         }
      }
      SimulationResult oneMoveSelected = controller.getModel().getSelectedResultDirect();
      assertTrue("1 move left in 037MeowthEndGame must deal > 0 score, got: " + oneMoveSelected,
            oneMoveSelected != null && oneMoveSelected.getNetScore().getAverage() > 0);

      // With 2 moves left, it can still prioritize the coin match.
      controller.setRemainingMoves(2);
      controller.getModel().computeNow();
      deadline = System.currentTimeMillis() + 15000L;
      while (controller.getModel().isProcessing() && System.currentTimeMillis() < deadline) {
         try {
            Thread.sleep(25);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            break;
         }
      }
      SimulationResult twoMovesSelected = controller.getModel().getSelectedResultDirect();
      assertTrue("2 moves left in 037MeowthEndGame should still prioritize coins, got: " + twoMovesSelected,
            twoMovesSelected != null && twoMovesSelected.getNetGold().getAverage() > 0);
   }
}
