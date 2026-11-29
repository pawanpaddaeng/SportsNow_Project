import { selectRows } from '../../../src/core/db/mysql';
import { getGameById } from '../../../src/game/db/games';
import { addApprovedPlayer, addStartedGame, addUser, api, asUser, cleanUpAfterTests } from '../helpers';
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

// checks the game's saved attendance is exactly these rows, in any order
async function expectAttendance(gameId: number, expected: { userId: number; noShow: number }[]): Promise<void> {
  const rows = await selectRows<{ user_id: number; no_show: number }>(
    'SELECT user_id, no_show FROM game_attendance WHERE game_id = ?', [gameId]);
  expect(rows.map((row) => ({ userId: row.user_id, noShow: Number(row.no_show) })))
    .toEqual(expect.arrayContaining(expected));
  expect(rows).toHaveLength(expected.length);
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

    // 2. mark it completed through the interface
    const response = await api.post(`/api/games/${gameId}/complete`).set(asUser(organizerId));

    // 3. check it was completed
    expectGameReply(response as ApiReply, { game_id: gameId, status: 'completed' });
    expect((await getGameById(gameId))?.status).toBe('completed');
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

    // 2. complete it, marking him a no-show
    const response = await api.post(`/api/games/${gameId}/complete`).set(asUser(organizerId))
      .send({ no_show_user_ids: [playerId] });
    expectGameReply(response as ApiReply, { game_id: gameId, status: 'completed' });

    // 3. check both attendances were saved, his as a no-show
    await expectAttendance(gameId, [{ userId: organizerId, noShow: 0 }, { userId: playerId, noShow: 1 }]);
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

    // 2. complete it without any no-shows
    const response = await api.post(`/api/games/${gameId}/complete`).set(asUser(organizerId));
    expectGameReply(response as ApiReply, { game_id: gameId, status: 'completed' });

    // 3. check he was saved as a no-show anyway
    await expectAttendance(gameId, [{ userId: organizerId, noShow: 0 }, { userId: playerId, noShow: 1 }]);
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
});
