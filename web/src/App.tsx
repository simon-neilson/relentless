import { lazy, Suspense } from 'react';
import { createBrowserRouter, Navigate, Outlet, RouterProvider } from 'react-router';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AuthGate } from './auth/AuthGate';
import { onSessionEnd } from './auth/session';
import { ApiError } from './api/client';
import { Shell } from './shell/Shell';
import { NotFound } from './shell/NotFound';
import { ScreenError } from './shell/ScreenError';
import { PanelProvider } from './shell/panel';
import { LogChatProvider } from './features/log/sharedChat';
import { CoachConversationProvider } from './features/coach/conversation';
import { ShareLink } from './features/sharing/ShareLink';
import { useManager } from './features/sharing/data';

const TodayPage = lazy(() => import('./features/today/TodayPage'));
const TrendsPage = lazy(() => import('./features/trends/TrendsPage'));
const TrainPage = lazy(() => import('./features/train/TrainPage'));
const BlockBuilderPage = lazy(() => import('./features/train/BlockBuilderPage'));
const ContextPage = lazy(() => import('./features/context/ContextPage'));
const HistoryPage = lazy(() => import('./features/history/HistoryPage'));
const CoachPage = lazy(() => import('./features/coach/CoachPage'));
const LogPage = lazy(() => import('./features/log/LogPage'));
const SettingsPage = lazy(() => import('./features/settings/SettingsPage'));
const UsagePage = lazy(() => import('./features/usage/UsagePage'));
const EstimatesPage = lazy(() => import('./features/trends/EstimatesPage'));
const BodyPhotosPage = lazy(() => import('./features/photos/BodyPhotosPage'));
const LibrariesPage = lazy(() => import('./features/library/LibrariesPage'));
const ExercisePage = lazy(() => import('./features/train/ExercisePage'));
const ImportsPage = lazy(() => import('./features/imports/ImportsPage'));
const DraftReviewPage = lazy(() => import('./features/imports/DraftReviewPage'));
const ImportPage = lazy(() => import('./features/imports/ImportPage'));
const AdminPage = lazy(() => import('./features/admin/AdminPage'));
const RecapPage = lazy(() => import('./features/recap/RecapPage'));
const GoalsPage = lazy(() => import('./features/goals/GoalsPage'));
const GoalPage = lazy(() => import('./features/goals/GoalPage'));
const MoneyPage = lazy(() => import('./features/money/MoneyPage'));
const PeoplePage = lazy(() => import('./features/sharing/PeoplePage'));
const PersonPage = lazy(() => import('./features/sharing/PersonPage'));

/** Today, or People for a manager here only for the people they look after (FR-SHR-01). */
function Home() {
  const manager = useManager();
  if (manager.isPending) return null;
  return manager.data?.managerOnly ? <Navigate to="/people" replace /> : <TodayPage />;
}

// Memory only: nothing is persisted to the browser (FR-WEB-11).
const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      retry: (failures, error) => !(error instanceof ApiError && error.status < 500) && failures < 2,
      refetchOnWindowFocus: true,
    },
  },
});

// Nothing one account loaded is kept once its session ends, before anyone else can sign in.
onSessionEnd(() => queryClient.clear());

// A data router, so an editor can ask before unsaved changes are left behind (useLeaveGuard).
const router = createBrowserRouter([
  {
    element: (
      <AuthGate>
        <PanelProvider>
          {/* Log and Ask your coach outlive their pages, so a reply carries on (D77). */}
          <CoachConversationProvider>
            <LogChatProvider>
              <Suspense fallback={null}>
                <Outlet />
              </Suspense>
            </LogChatProvider>
          </CoachConversationProvider>
        </PanelProvider>
      </AuthGate>
    ),
    children: [
      {
        element: <Shell />,
        children: [
          {
            // A screen that fails shows why inside the shell.
            errorElement: <ScreenError />,
            children: [
              { index: true, element: <Home /> },
              { path: 'log', element: <LogPage /> },
              { path: 'train', element: <TrainPage /> },
              { path: 'train/blocks/new', element: <BlockBuilderPage /> },
              { path: 'train/blocks/:id/edit', element: <BlockBuilderPage /> },
              { path: 'trends', element: <TrendsPage /> },
              { path: 'goals', element: <GoalsPage /> },
              { path: 'goals/:id', element: <GoalPage /> },
              { path: 'your-week', element: <RecapPage /> },
              { path: 'coach', element: <CoachPage /> },
              { path: 'coach/ask', element: <CoachPage /> },
              { path: 'coach/weekly', element: <CoachPage /> },
              { path: 'coach/suggestions', element: <CoachPage /> },
              { path: 'coach/:kind/:id', element: <CoachPage /> },
              { path: 'trends/photos', element: <BodyPhotosPage /> },
              { path: 'trends/estimates', element: <EstimatesPage /> },
              { path: 'trends/estimates/:key', element: <EstimatesPage /> },
              { path: 'you/coach', element: <ContextPage /> },
              { path: 'you/coach/:sectionId', element: <ContextPage /> },
              { path: 'you/libraries', element: <LibrariesPage /> },
              { path: 'you/libraries/exercises/:id', element: <ExercisePage /> },
              { path: 'you/imports', element: <ImportsPage /> },
              { path: 'you/imports/drafts/:draftId', element: <DraftReviewPage /> },
              { path: 'you/imports/:importId', element: <ImportPage /> },
              { path: 'you/money', element: <MoneyPage /> },
              { path: 'you/history', element: <HistoryPage /> },
              { path: 'you/settings', element: <SettingsPage /> },
              { path: 'you/usage', element: <UsagePage /> },
              { path: 'admin', element: <AdminPage /> },
              // Sharing with a manager (SPEC §4.26): a manager's People, and a code's link.
              { path: 'people', element: <PeoplePage /> },
              { path: 'people/:shareId', element: <PersonPage /> },
              { path: 'people/:shareId/:tab', element: <PersonPage /> },
              { path: 'people/:shareId/:tab/:itemId', element: <PersonPage /> },
              { path: 'share/:code', element: <ShareLink /> },
              // The demo link (FR-ACC-12): signed out it shows the demo chooser, signed in it's Today.
              { path: 'demo', element: <Navigate to="/" replace /> },
              { path: '*', element: <NotFound /> },
            ],
          },
        ],
      },
    ],
  },
]);

export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>
  );
}
