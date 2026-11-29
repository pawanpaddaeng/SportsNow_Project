import { selectRows } from '../../../src/core/db/mysql';
import { getGameById } from '../../../src/game/db/games';
import {
  addApprovedPlayer,
  addGame,
  addPlayer,
  addStartedGame,
  addUser,
  api,
  asUser,
  cleanUpAfterTests,
  MISSING_GAME_ID,
  setGameStatus,
} from '../helpers';
import { type ApiReply, expectGameReply } from '../../sharedHelpers';

let organizerId: number;

beforeEach(async () => {
  organizerId = await addUser('Olivia');
});

cleanUpAfterTests();

// the organizer's started game, which Paul joined through an approved request and then left
async function addGameAPlayerLeft(): Promise<{ gameId: number; playerId: number }> {
  const playerId = await addUser('Paul');
  const gameId = await addStartedGame(organizerId);
  await addApprovedPlayer(gameId, playerId);
  expect((await api.post(`/api/games/${gameId}/leave`).set(asUser(playerId))).status).toBe(200);
  return { gameId, playerId };
}

// the organizer completes the game through the interface with these no-shows, and it's completed
async function completeAsOrganizer(gameId: number, noShowUserIds: number[] = []): Promise<void> {
  const response = await api.post(`/api/games/${gameId}/complete`).set(asUser(organizerId))
    .send({ no_show_user_ids: noShowUserIds });
  expectGameReply(response as ApiReply, { game_id: gameId, status: 'completed' });
}

// checks the game's saved attendance is the organizer, who showed up, and the player as a no-show
async function expectPlayerNoShow(gameId: number, playerId: number): Promise<void> {
  const rows = await selectRows<{ user_id: number; no_show: number }>(
    'SELECT user_id, no_show FROM game_attendance WHERE game_id = ?', [gameId]);
  expect(rows.map((row) => ({ userId: row.user_id, noShow: Number(row.no_show) })))
    .toEqual(expect.arrayContaining([{ userId: organizerId, noShow: 0 }, { userId: playerId, noShow: 1 }]));
  expect(rows).toHaveLength(2);
}

// Interface POST /api/games/{gameId}/complete
describe('Unmocked: POST /api/games/{gameId}/complete', () => {
  // Input: the organizer marks their started game as completed
  // Expected status code: 200
  // Expected behavior: the game goes from "scheduled" (in progress) to "completed" in the database
  // Expected output: { msg: "success", game } with game.status "completed"
  test('Organizer marks their started game completed', async () => {
    // 1. the organizer's game that started yesterday
    const gameId = await addStartedGame(organizerId);
    expect((await getGameById(gameId))?.status).toBe('scheduled');

    // 2. mark it completed through the interface, and check it was completed
    await completeAsOrganizer(gameId);
    expect((await getGameById(gameId))?.status).toBe('completed');
  });

  // Input: the organizer completes their started game with Ben and Cara in it, marking Ben as a
  //   no-show and sending his id twice
  // Expected status code: 200
  // Expected behavior: each player's attendance is saved once, with only Ben as a no-show
  // Expected output: { msg: "success", game } with game.status "completed"
  test('Organizer marks players who did not show up', async () => {
    // 1. the organizer's started game with two players
    const benId = await addUser('Ben');
    const caraId = await addUser('Cara');
    const gameId = await addStartedGame(organizerId);
    await addPlayer(gameId, benId);
    await addPlayer(gameId, caraId);

    // 2. complete it with Ben unticked, his id sent twice
    await completeAsOrganizer(gameId, [benId, benId]);

    // 3. check who was saved as a no-show
    const attendance = await selectRows<{ user_id: number; no_show: number }>(
      'SELECT user_id, no_show FROM game_attendance WHERE game_id = ?', [gameId]);
    const noShows = new Map(attendance.map((row) => [row.user_id, Number(row.no_show)]));
    expect(attendance).toHaveLength(3);
    expect(noShows).toEqual(new Map([[organizerId, 0], [benId, 1], [caraId, 0]]));
  });

  // Input: a player who didn't show up leaves the game after it started, then the organizer
  //   completes it and marks them a no-show
  // Expected status code: 200
  // Expected behavior: the organizer still sees the player in left_players, and the player's
  //   attendance is saved as a no-show, so leaving mid-game doesn't escape the penalty
  // Expected output: { msg: "success", game } with game.status "completed"
  test('A player who left after the start is still marked a no-show', async () => {
    // 1. a started game that Paul left, and the organizer still sees him
    const { gameId, playerId } = await addGameAPlayerLeft();
    const details = await api.get(`/api/games/${gameId}`).set(asUser(organizerId));
    expect(details.body.left_players).toEqual([
      { user_id: playerId, first_name: 'Paul', last_name: 'Tester', no_show: false },
    ]);

    // 2. complete it marking him a no-show, and check both attendances were saved, his as a no-show
    await completeAsOrganizer(gameId, [playerId]);
    await expectPlayerNoShow(gameId, playerId);
  });

  // Input: a player leaves the game after it started, then the organizer completes it
  //   without listing them as a no-show
  // Expected status code: 200
  // Expected behavior: the player is saved as a no-show anyway, since anyone who left after
  //   the start is one, whatever the app sends
  // Expected output: { msg: "success", game } with game.status "completed"
  test('A player who left after the start is a no-show even when not listed', async () => {
    // 1. a started game that Paul left
    const { gameId, playerId } = await addGameAPlayerLeft();

    // 2. complete it without any no-shows, and check he was saved as a no-show anyway
    await completeAsOrganizer(gameId);
    await expectPlayerNoShow(gameId, playerId);
  });

  // Input: the organizer completes their started game with a no-show id that isn't a user id
  // Expected status code: 400
  // Expected behavior: the game is left as it was
  // Expected output: { msg: "invalid_request", error: "no_show_user_ids must be a list of user ids" }
  test('A malformed no-show list is rejected', async () => {
    // 1. the organizer's game that started yesterday
    const gameId = await addStartedGame(organizerId);

    // 2. complete it with a malformed list through the interface
    const response = await api.post(`/api/games/${gameId}/complete`).set(asUser(organizerId))
      .send({ no_show_user_ids: ['seven'] });

    // 3. check it was rejected and the game didn't change
    expect(response.status).toBe(400);
    expect(response.body).toEqual({
      msg: 'invalid_request',
      error: 'no_show_user_ids must be a list of user ids',
    });
    expect((await getGameById(gameId))?.status).toBe('scheduled');
  });

  // Input: a player who isn't the organizer completes the game, the organizer completes a game
  //   no game has the id of, one that was already completed, and one that hasn't started
  // Expected status code: 403, 404, 409 and 409
  // Expected behavior: no game changes
  // Expected output: { msg: "forbidden" }, { msg: "not_found" }, { msg: "game_completed" } and
  //   { msg: "game_not_started" }
  test('Games that cannot be completed are turned down', async () => {
    const playerId = await addUser('Paul');
    const startedId = await addStartedGame(organizerId);
    await addPlayer(startedId, playerId);
    const completedId = await addStartedGame(organizerId);
    await setGameStatus(completedId, 'completed');
    const upcomingId = await addGame(organizerId);

    const cases: [number, number, number, string][] = [
      [startedId, playerId, 403, 'forbidden'],
      [MISSING_GAME_ID, organizerId, 404, 'not_found'],
      [completedId, organizerId, 409, 'game_completed'],
      [upcomingId, organizerId, 409, 'game_not_started'],
    ];
    for (const [gameId, userId, status, msg] of cases) {
      const response = await api.post(`/api/games/${gameId}/complete`).set(asUser(userId));
      expect(response.status).toBe(status);
      expect(response.body).toMatchObject({ msg });
    }
    expect((await getGameById(startedId))?.status).toBe('scheduled');
    expect((await getGameById(upcomingId))?.status).toBe('scheduled');
  });
});
