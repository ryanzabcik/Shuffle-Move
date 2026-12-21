package shuffle.test.fwk;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

import shuffle.fwk.ShuffleController;
import shuffle.fwk.config.EntryType;
import shuffle.fwk.data.Board;
import shuffle.fwk.data.Species;
import shuffle.fwk.data.Stage;
import shuffle.fwk.data.simulation.SimulationResult;

public class MetalCountdownSocketTest {

   private static final String KEY_AUTO_COMPUTE = "AUTO_COMPUTE";
   private static final String KEY_NUM_FEEDERS = "NUM_FEEDERS";

   private ShuffleController controller;
   private Species sA;
   private Species sB;
   private Species sC;
   private Species sD;

   @Before
   public void setUp() {
      controller = new ShuffleController();
      controller.getPreferencesManager().setEntry(EntryType.BOOLEAN, KEY_AUTO_COMPUTE, false);
      controller.getPreferencesManager().setEntry(EntryType.INTEGER, KEY_NUM_FEEDERS, 0);
      Stage stage = controller.getModel().getStageManager().getStageValue("001");
      assertNotNull("Stage 001 is missing.", stage);
      controller.setCurrentStage(stage);
      controller.loadDefaultGrid();

      sA = controller.getModel().getSpeciesManager().getSpeciesByName("Espurr");
      sB = controller.getModel().getSpeciesManager().getSpeciesByName("Audino");
      sC = controller.getModel().getSpeciesManager().getSpeciesByName("Pidgey");
      sD = controller.getModel().getSpeciesManager().getSpeciesByName("Happiny");
      assertNotNull(sA);
      assertNotNull(sB);
      assertNotNull(sC);
      assertNotNull(sD);
   }

   private void setupMetalTestBoard() {
      Board b = controller.getModel().getBoard();
      // Fill with non-matching alternating pattern using 4 species so no initial 3-match exists
      // Using (r + c * 2) % 4 ensures no accidental 3-in-a-row horizontally or vertically.
      Species[] palette = new Species[] { sA, sB, sC, sD };
      for (int r = 1; r <= Board.NUM_ROWS; r++) {
         for (int c = 1; c <= Board.NUM_COLS; c++) {
            int idx = ((r - 1) + (c - 1) * 2) % palette.length;
            b.setSpeciesAt(r, c, palette[idx]);
            b.setFrozenAt(r, c, false);
         }
      }
      // Place metal blocks in row 6 (bottom) at cols 1, 2, 3 so they do not fall
      b.setSpeciesAt(6, 1, Species.METAL);    // Metal (5) -> Metal_4
      b.setSpeciesAt(6, 2, Species.METAL_4);  // Metal_4 -> Metal_3
      b.setSpeciesAt(6, 3, Species.METAL_1);  // Metal_1 -> Air (erased)

      // Set up a guaranteed simple 3-match swap in row 1: swapping (1,1) <-> (2,1) makes sA,sA,sA at row 1 cols 1..3
      b.setSpeciesAt(1, 1, sB);
      b.setSpeciesAt(1, 2, sA);
      b.setSpeciesAt(1, 3, sA);
      b.setSpeciesAt(1, 4, sC);
      b.setSpeciesAt(2, 1, sA);
      b.setSpeciesAt(2, 2, sC);
      b.setSpeciesAt(2, 3, sD);
      b.setSpeciesAt(2, 4, sB);
      controller.getModel().getBoardManager().setBoard(b);
   }

   private SimulationResult computeAndFindMove(List<Integer> expectedMove) {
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
      Collection<SimulationResult> results = controller.getModel().getBestResultsDirect();
      assertNotNull("Expected simulation results", results);
      assertFalse("Expected non-empty simulation results", results.isEmpty());
      for (SimulationResult r : results) {
         if (expectedMove.equals(r.getMove())) {
            return r;
         }
      }
      return controller.getModel().getSelectedResultDirect();
   }

   @Test
   public void testDoSelectedMoveQuietDecrementsMetalAndPreservesUndo() {
      setupMetalTestBoard();
      List<Integer> swap = Arrays.asList(1, 1, 2, 1);
      SimulationResult chosen = computeAndFindMove(swap);
      assertNotNull(chosen);
      List<Integer> chosenMove = chosen.getMove();
      assertEquals("Expected 4-coord move", 4, chosenMove.size());

      int movesBefore = controller.getModel().getRemainingMoves();
      boolean applied = controller.doSelectedMoveQuiet(chosenMove);
      assertTrue("Expected doSelectedMoveQuiet to apply move", applied);
      assertFalse("Quiet move must not trigger background recomputation", controller.getModel().isProcessing());

      Board after = controller.getModel().getBoard();
      String dbg = "move=" + chosenMove + "\n" + after.toString();
      assertEquals(dbg, Species.METAL_4, after.getSpeciesAt(6, 1));
      assertEquals(dbg, Species.METAL_3, after.getSpeciesAt(6, 2));
      // Metal_1 at (6,3) is erased and gravity drops Espurr into (6,3), leaving Air at (2,3)
      assertEquals(dbg, sA, after.getSpeciesAt(6, 3));
      assertEquals(dbg, Species.AIR, after.getSpeciesAt(2, 3));
      assertEquals(Math.max(movesBefore - 1, 1), controller.getModel().getRemainingMoves());

      controller.undoMove();
      Board undone = controller.getModel().getBoard();
      assertEquals(Species.METAL, undone.getSpeciesAt(6, 1));
      assertEquals(Species.METAL_4, undone.getSpeciesAt(6, 2));
      assertEquals(Species.METAL_1, undone.getSpeciesAt(6, 3));
   }

   @Test
   public void testHandleSocketApplyMoveAndGetBoard() {
      setupMetalTestBoard();
      String boardResp = ShuffleController.handleSocketCommand(controller, "getBoard");
      assertTrue("Expected BOARD prefix, got: " + boardResp, boardResp.startsWith("BOARD "));
      String[] parts = boardResp.substring("BOARD ".length()).split("\\|");
      assertEquals(2, parts.length);
      assertEquals(36, parts[0].split(",").length);
      assertEquals(36, parts[1].split(",").length);

      List<Integer> swap = Arrays.asList(1, 1, 2, 1);
      SimulationResult chosen = computeAndFindMove(swap);
      assertNotNull(chosen);
      List<Integer> m = chosen.getMove();
      assertEquals(4, m.size());

      // Invalid coords should not apply (pick a move unlikely to be best/valid)
      String badResp = ShuffleController.handleSocketCommand(controller, "applyMove 6,1 -> 6,2");
      assertEquals("ERR:move_not_applied", badResp);

      // Valid move should apply and return decremented board
      String moveCmd = String.format("applyMove %d,%d -> %d,%d", m.get(0), m.get(1), m.get(2), m.get(3));
      String okResp = ShuffleController.handleSocketCommand(controller, moveCmd);
      assertTrue("Expected OK BOARD prefix, got: " + okResp, okResp.startsWith("OK BOARD "));
      String[] okParts = okResp.substring("OK BOARD ".length()).split("\\|");
      String[] species = okParts[0].split(",");
      assertEquals(36, species.length);
      assertEquals(Species.METAL_4.getName(), species[5 * 6 + 0]);
      assertEquals(Species.METAL_3.getName(), species[5 * 6 + 1]);
      assertEquals(sA.getName(), species[5 * 6 + 2]);
      assertEquals(Species.AIR.getName(), species[1 * 6 + 2]);
      assertFalse(controller.getModel().isProcessing());

      // Malformed command
      assertEquals("ERR:invalid_move", ShuffleController.handleSocketCommand(controller, "applyMove bad"));
      assertEquals("ok", ShuffleController.handleSocketCommand(controller, "ping"));
   }

   @Test
   public void testLoadNewBoardDoesNotHangWhenUnchanged() {
      // First load populates / syncs from config
      long start1 = System.currentTimeMillis();
      String r1 = ShuffleController.handleSocketCommand(controller, "loadNewBoard");
      long elapsed1 = System.currentTimeMillis() - start1;
      assertNotNull(r1);
      assertFalse("First loadNewBoard must clear processing", controller.getModel().isProcessing());
      assertTrue("First loadNewBoard took too long: " + elapsed1 + "ms", elapsed1 < 10000);

      // Second load with unchanged files must NOT hang waiting on isProcessing()
      long start2 = System.currentTimeMillis();
      String r2 = ShuffleController.handleSocketCommand(controller, "loadNewBoard");
      long elapsed2 = System.currentTimeMillis() - start2;
      assertNotNull(r2);
      assertFalse("Second loadNewBoard must clear processing", controller.getModel().isProcessing());
      assertTrue("Second loadNewBoard took too long: " + elapsed2 + "ms", elapsed2 < 5000);
   }
}
