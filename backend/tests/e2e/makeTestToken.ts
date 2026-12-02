import { pool, selectRows } from '../../src/core/db/mysql';
import { logError } from '../../src/core/logger';
import { createAuthToken } from '../../src/user/auth/jwt';

/*  Prints a sign-in token for a test user the frontend E2E tests saved, so a test can act as
    that user through the server, e.g. FriendSystemTest sending a live chat message as Charlie
    Chatter. Run by scripts/run-e2e-user-b inside the backend container when a test asks:

      docker compose exec -T backend npx tsx tests/e2e/makeTestToken.ts <Google id>

    Only users whose Google id starts with "e2e-" can get a token. No real account has such an
    id, so this can never sign in as a real user.
 */

const TEST_GOOGLE_ID_PREFIX = 'e2e-';

async function printToken(googleId: string): Promise<void> {
  const rows = await selectRows<{ user_id: number }>('SELECT user_id FROM users WHERE google_id = ?', [googleId]);
  const user = rows[0];
  if (!user) throw new Error(`No test user has the Google id ${googleId}. The test saves it before asking.`);
  console.log(createAuthToken(user.user_id));
}

async function main(): Promise<void> {
  const googleId = process.argv[2];
  if (!googleId?.startsWith(TEST_GOOGLE_ID_PREFIX)) {
    throw new Error(`Usage: npx tsx tests/e2e/makeTestToken.ts <Google id starting with "${TEST_GOOGLE_ID_PREFIX}">`);
  }
  try {
    await printToken(googleId);
  } finally {
    await pool.end();
  }
}

main().catch((error: unknown) => {
  logError('Could not make the test token', error);
  process.exitCode = 1;
});
