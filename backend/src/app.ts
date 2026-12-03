import express, { type Express } from 'express';
import { chatsRouter } from './chat/routes/chatRoutes';
import { handleRouteErrors } from './core/http/asyncRoute';
import { friendRequestsRouter } from './friend/routes/friendRequestRoutes';
import { friendsRouter } from './friend/routes/friendRoutes';
import { gamesRouter } from './game/routes/gameRoutes';
import { invitesRouter } from './game/routes/inviteRoutes';
import { joinRequestsRouter } from './game/routes/joinRequestRoutes';
import { notificationsRouter } from './notification/routes/notificationRoutes';
import { ratingsRouter } from './review/routes/ratingRoutes';
import { authRouter } from './user/routes/authRoutes';
import { usersRouter } from './user/routes/userRoutes';
import { publicProfileRouter } from './user/routes/publicProfileRoutes';

export function createApp(): Express {
  const app = express();
  app.use(express.json())

  app.use(authRouter());
  app.use(gamesRouter());
  app.use(joinRequestsRouter());
  app.use(invitesRouter());
  app.use(friendsRouter());
  app.use(friendRequestsRouter());
  app.use(usersRouter());
  app.use(chatsRouter());
  app.use(ratingsRouter());
  app.use(publicProfileRouter());
  app.use(notificationsRouter());

  // lets anyone check the server is up, without signing in
  app.get('/health', (_req, res) => {
    res.json({ status: 'ok' });
  });

  // any route not matched above is answered 404 Not Found
  app.use((_req, res) => {
    res.status(404).json({ error: 'Not Found' });
  });

  // unexpected errors in the routes become 500 server_error, after every route
  app.use(handleRouteErrors);

  return app;
}
