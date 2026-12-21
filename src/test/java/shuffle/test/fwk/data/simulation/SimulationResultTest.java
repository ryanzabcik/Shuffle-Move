/*  ShuffleMove - A program for identifying and simulating ideal moves in the game
 *  called Pokemon Shuffle.
 *  
 *  Copyright (C) 2015  Andrew Meyers
 *  
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *  
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package shuffle.test.fwk.data.simulation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

import shuffle.fwk.GradingMode;
import shuffle.fwk.config.ConfigFactory;
import shuffle.fwk.config.manager.BoardManager;
import shuffle.fwk.config.manager.GradingModeManager;
import shuffle.fwk.config.manager.SpeciesManager;
import shuffle.fwk.data.Board;
import shuffle.fwk.data.Species;
import shuffle.fwk.data.Stage;
import shuffle.fwk.data.Team;
import shuffle.fwk.data.TeamImpl;
import shuffle.fwk.data.simulation.SimulationCore;
import shuffle.fwk.data.simulation.SimulationResult;
import shuffle.fwk.data.simulation.SimulationUser;
import shuffle.fwk.data.simulation.util.NumberSpan;

/**
 * Unit and regression tests for {@link SimulationResult} and {@link SimulationCore} lookahead.
 */
public class SimulationResultTest {

   private static class TestableSimulationCore extends SimulationCore {
      private static final long serialVersionUID = 1L;

      TestableSimulationCore(SimulationUser user, UUID processUUID) {
         super(user, processUUID);
      }

      void applyMaxResultsN(Collection<SimulationResult> results) {
         setMaxResultsN(results);
      }
   }

   private static SimulationResult createResult(List<Integer> move, double rightSideGoldScore, UUID id) {
      NumberSpan zero = new NumberSpan(0);
      return new SimulationResult(move, new Board(), zero, zero, zero, id, zero, zero, zero,
            new NumberSpan(rightSideGoldScore), zero, zero, 0L);
   }

   private static SimulationUser createUserProxy(ConfigFactory factory, BoardManager boardManager, Team team,
         int megaProgress, boolean megaAllowed, int remainingHealth, int remainingMoves,
         AtomicReference<UUID> acceptedIdRef, AtomicInteger acceptCallCount,
         AtomicReference<Collection<SimulationResult>> acceptedResultsRef) {
      return (SimulationUser) Proxy.newProxyInstance(
            SimulationUser.class.getClassLoader(),
            new Class<?>[] { SimulationUser.class },
            (proxy, method, args) -> {
               switch (method.getName()) {
                  case "getPreferredNumFeeders":
                     return 1;
                  case "getBoardManager":
                     return boardManager;
                  case "getRosterManager":
                     return factory.getRosterManager();
                  case "getSpeciesManager":
                     return factory.getSpeciesManager();
                  case "getCurrentTeam":
                     return team;
                  case "getMegaProgress":
                     return megaProgress;
                  case "isMegaAllowed":
                     return megaAllowed;
                  case "getEffectManager":
                     return factory.getEffectManager();
                  case "getRemainingHealth":
                     return remainingHealth;
                  case "getRemainingMoves":
                     return remainingMoves;
                  case "getDisabledEffects":
                     return Collections.emptyList();
                  case "getAttackPowerUp":
                     return false;
                  case "getEffectThreshold":
                     return 3;
                  case "getGradingModeManager":
                     return factory.getGradingModeManager();
                  case "isMobileMode":
                     return false;
                  case "getAcceptedId":
                     return acceptedIdRef.get();
                  case "acceptResults":
                     acceptCallCount.incrementAndGet();
                     @SuppressWarnings("unchecked")
                     Collection<SimulationResult> res = (Collection<SimulationResult>) args[0];
                     acceptedResultsRef.set(res);
                     return null;
                  default:
                     Class<?> retType = method.getReturnType();
                     if (retType == boolean.class) {
                        return false;
                     }
                     if (retType == int.class) {
                        return 0;
                     }
                     if (retType == long.class) {
                        return 0L;
                     }
                     if (retType == double.class) {
                        return 0.0;
                     }
                     if (retType == float.class) {
                        return 0.0f;
                     }
                     return null;
               }
            });
   }

   private static void populateBoard(Board board, SpeciesManager speciesManager, String[][] grid, boolean[][] frozen) {
      board.clear();
      for (int r = 1; r <= Board.NUM_ROWS; r++) {
         for (int c = 1; c <= Board.NUM_COLS; c++) {
            Species species = speciesManager.getSpeciesByName(grid[r - 1][c - 1]);
            board.setSpeciesAt(r, c, species);
            if (frozen != null && frozen[r - 1][c - 1]) {
               board.setFrozenAt(r, c, true);
            }
         }
      }
   }

   private static ConfigFactory createEarlyGameFactory() {
      ConfigFactory factory = new ConfigFactory();
      GradingModeManager gradingModeManager = factory.getGradingModeManager();
      GradingMode earlyMode = gradingModeManager.getGradingModeValue("037MeowthEarlyGame");
      gradingModeManager.setCurrentGradingMode(earlyMode);
      return factory;
   }

   @Test
   public void testGetMaxRightSideGoldScoreEmptyChildren() {
      SimulationResult leaf = createResult(Arrays.asList(1, 1, 1, 2), 10.0, UUID.randomUUID());
      Optional<SimulationResult> max = leaf.getMaxRightSideGoldScore();
      assertFalse("Result with no children should return Optional.empty()", max.isPresent());
   }

   @Test
   public void testGetMaxRightSideGoldScoreNestedChildren() {
      UUID id = UUID.randomUUID();
      SimulationResult root = createResult(Arrays.asList(1, 1, 1, 2), 5.0, id);
      SimulationResult childLow = createResult(Arrays.asList(2, 1, 2, 2), 20.0, id);
      SimulationResult childWithGrandchildren = createResult(Arrays.asList(3, 1, 3, 2), 100.0, id);
      SimulationResult grandChildLow = createResult(Arrays.asList(4, 1, 4, 2), 15.0, id);
      SimulationResult grandChildHigh = createResult(Arrays.asList(5, 1, 5, 2), 50.0, id);

      childLow.setParent(root);
      childWithGrandchildren.setParent(root);
      grandChildLow.setParent(childWithGrandchildren);
      grandChildHigh.setParent(childWithGrandchildren);
      childWithGrandchildren.setChildren(Arrays.asList(grandChildLow, grandChildHigh));
      root.setChildren(Arrays.asList(childLow, childWithGrandchildren));

      Optional<SimulationResult> max = root.getMaxRightSideGoldScore();
      assertTrue("Nested tree should return a best leaf", max.isPresent());
      assertSame("Should select the leaf node with highest rightSideGoldScore", grandChildHigh, max.get());
   }

   @Test
   public void testSetMaxResultsNWithDeadEndMove() {
      ConfigFactory factory = createEarlyGameFactory();
      BoardManager boardManager = new BoardManager(factory);
      TeamImpl team = new TeamImpl();
      UUID id = UUID.randomUUID();
      SimulationUser user = createUserProxy(factory, boardManager, team, 0, false, 1000, 5,
            new AtomicReference<>(id), new AtomicInteger(), new AtomicReference<>());
      TestableSimulationCore core = new TestableSimulationCore(user, id);

      SimulationResult moveWithChildren = createResult(Arrays.asList(1, 1, 1, 2), 10.0, id);
      SimulationResult childLow = createResult(Arrays.asList(2, 1, 2, 2), 4.0, id);
      SimulationResult childHigh = createResult(Arrays.asList(3, 1, 3, 2), 20.0, id);
      childLow.setParent(moveWithChildren);
      childHigh.setParent(moveWithChildren);
      moveWithChildren.setChildren(Arrays.asList(childLow, childHigh));

      SimulationResult deadEndMove = createResult(Arrays.asList(4, 1, 4, 2), 15.0, id);

      core.applyMaxResultsN(Arrays.asList(moveWithChildren, deadEndMove));

      // Best child (20.0) contributes 20.0 / 2 = 10.0; parent itself must not be re-added.
      assertEquals(20.0, moveWithChildren.getRightSideGoldScore().getAverage(), 0.001);
      // Dead-end move with no children must stay unchanged.
      assertEquals(15.0, deadEndMove.getRightSideGoldScore().getAverage(), 0.001);
   }

   @Test
   public void testLookaheadCompletesWithDeadEndFollowUpBoard() {
      ConfigFactory factory = createEarlyGameFactory();
      SpeciesManager speciesManager = factory.getSpeciesManager();
      BoardManager boardManager = new BoardManager(factory);
      ForkJoinPool pool = new ForkJoinPool(Runtime.getRuntime().availableProcessors());
      try {
         // Case 1: Stage 037 with Mega Kangaskhan active (Screenshot 2)
         Stage stage037 = factory.getStageManager().getStageValue("037");
         boardManager.setStage(stage037);
         TeamImpl meowthTeam = new TeamImpl();
         meowthTeam.addName("Arceus", '0');
         meowthTeam.addName("Bouffalant", '1');
         meowthTeam.addName("Coin", '2');
         meowthTeam.addName("Conkeldurr", '3');
         meowthTeam.addName("Kangaskhan", '4');
         meowthTeam.addName("Wood", '5');
         meowthTeam.setMegaSlot("Kangaskhan");

         String[][] meowthGrid = {
               { "Conkeldurr", "Bouffalant", "Kangaskhan", "Arceus", "Kangaskhan", "Bouffalant" },
               { "Kangaskhan", "Arceus", "Conkeldurr", "Conkeldurr", "Bouffalant", "Coin" },
               { "Conkeldurr", "Bouffalant", "Kangaskhan", "Arceus", "Arceus", "Coin" },
               { "Kangaskhan", "Arceus", "Conkeldurr", "Arceus", "Bouffalant", "Kangaskhan" },
               { "Bouffalant", "Kangaskhan", "Conkeldurr", "Kangaskhan", "Bouffalant", "Coin" },
               { "Kangaskhan", "Conkeldurr", "Bouffalant", "Kangaskhan", "Conkeldurr", "Coin" }
         };
         populateBoard(boardManager.getBoard(), speciesManager, meowthGrid, null);
         boardManager.getBoard().setMegaProgress(99);

         UUID meowthId = UUID.randomUUID();
         AtomicInteger meowthCalls = new AtomicInteger();
         AtomicReference<Collection<SimulationResult>> meowthResults = new AtomicReference<>();
         SimulationUser meowthUser = createUserProxy(factory, boardManager, meowthTeam, 99, true, 179, 3,
               new AtomicReference<>(meowthId), meowthCalls, meowthResults);
         SimulationCore meowthCore = new SimulationCore(meowthUser, meowthId);
         pool.invoke(meowthCore);

         assertEquals("Meowth simulation should call acceptResults once", 1, meowthCalls.get());
         assertTrue("Meowth simulation should return non-empty results",
               meowthResults.get() != null && !meowthResults.get().isEmpty());

         // Case 2: Sparse frozen GHOST board (Screenshot 1)
         Stage stageGhost = factory.getStageManager().getStageValue("GHOST");
         boardManager.setStage(stageGhost);
         TeamImpl ghostTeam = new TeamImpl();
         ghostTeam.addName("Banette", '1');
         ghostTeam.addName("Gengar", '2');
         ghostTeam.addName("Giratina", '3');
         ghostTeam.addName("Froslass", '4');
         ghostTeam.addName("Metal", '5');
         ghostTeam.addName("Wood", '6');

         String[][] ghostGrid = {
               { "Metal", "Froslass", "Wood", "Giratina", "Giratina", "Gengar" },
               { "Banette", "Banette", "Wood", "Banette", "Gengar", "Gengar" },
               { "Air", "Air", "Air", "Air", "Giratina", "Air" },
               { "Air", "Air", "Air", "Air", "Air", "Air" },
               { "Air", "Gengar", "Air", "Air", "Froslass", "Froslass" },
               { "Gengar", "Banette", "Air", "Air", "Giratina", "Giratina" }
         };
         boolean[][] ghostFrozen = {
               { false, true, false, true, false, false },
               { true, true, true, true, true, true },
               { false, false, false, false, true, false },
               { false, false, false, false, false, false },
               { false, false, false, false, false, false },
               { false, false, false, false, false, false }
         };
         populateBoard(boardManager.getBoard(), speciesManager, ghostGrid, ghostFrozen);
         boardManager.getBoard().setMegaProgress(0);

         UUID ghostId = UUID.randomUUID();
         AtomicInteger ghostCalls = new AtomicInteger();
         AtomicReference<Collection<SimulationResult>> ghostResults = new AtomicReference<>();
         SimulationUser ghostUser = createUserProxy(factory, boardManager, ghostTeam, 0, false, 7430, 9,
               new AtomicReference<>(ghostId), ghostCalls, ghostResults);
         SimulationCore ghostCore = new SimulationCore(ghostUser, ghostId);
         pool.invoke(ghostCore);

         assertEquals("Ghost simulation should call acceptResults once", 1, ghostCalls.get());
         assertTrue("Ghost simulation should return non-empty results",
               ghostResults.get() != null && !ghostResults.get().isEmpty());
      } finally {
         pool.shutdown();
      }
   }

   @Test
   public void testComputeFailureSubmitsEmptyResultsOnlyWhenCurrent() {
      ConfigFactory factory = createEarlyGameFactory();
      BoardManager boardManager = new BoardManager(factory);
      TeamImpl team = new TeamImpl();
      ForkJoinPool pool = new ForkJoinPool(1);
      try {
         UUID currentId = UUID.randomUUID();
         AtomicInteger currentCalls = new AtomicInteger();
         AtomicReference<Collection<SimulationResult>> currentResults = new AtomicReference<>();
         SimulationUser currentUser = createUserProxy(factory, boardManager, team, 0, false, 1000, 5,
               new AtomicReference<>(currentId), currentCalls, currentResults);
         SimulationCore failingCurrent = new SimulationCore(currentUser, currentId) {
            private static final long serialVersionUID = 1L;

            @Override
            protected Collection<SimulationResult> computeN(Board b, int n) {
               throw new RuntimeException("boom");
            }
         };
         pool.invoke(failingCurrent);
         assertEquals("Current failing simulation should submit empty results", 1, currentCalls.get());
         assertTrue("Submitted results should be empty on failure",
               currentResults.get() != null && currentResults.get().isEmpty());

         UUID staleId = UUID.randomUUID();
         UUID newerId = UUID.randomUUID();
         AtomicInteger staleCalls = new AtomicInteger();
         AtomicReference<Collection<SimulationResult>> staleResults = new AtomicReference<>();
         SimulationUser staleUser = createUserProxy(factory, boardManager, team, 0, false, 1000, 5,
               new AtomicReference<>(newerId), staleCalls, staleResults);
         SimulationCore failingStale = new SimulationCore(staleUser, staleId) {
            private static final long serialVersionUID = 1L;

            @Override
            protected Collection<SimulationResult> computeN(Board b, int n) {
               throw new RuntimeException("boom");
            }
         };
         pool.invoke(failingStale);
         assertEquals("Stale failing simulation must not call acceptResults", 0, staleCalls.get());
      } finally {
         pool.shutdown();
      }
   }
}
