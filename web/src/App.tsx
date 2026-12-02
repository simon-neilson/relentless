import { lazy, Suspense } from 'react';
import { BrowserRouter, Route, Routes } from 'react-router';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AuthGate } from './auth/AuthGate';
import { ApiError } from './api/client';
import { Shell } from './shell/Shell';
import { NotFound } from './shell/NotFound';
import { PanelProvider } from './shell/panel';

const TodayPage = lazy(() => import('./features/today/TodayPage'));
const TrendsPage = lazy(() => import('./features/trends/TrendsPage'));
const TrainPage = lazy(() => import('./features/train/TrainPage'));
const BlockBuilderPage = lazy(() => import('./features/train/BlockBuilderPage'));
const ContextPage = lazy(() => import('./features/context/ContextPage'));
const HistoryPage = lazy(() => import('./features/history/HistoryPage'));
const SettingsPage = lazy(() => import('./features/settings/SettingsPage'));
const BodyPhotosPage = lazy(() => import('./features/photos/BodyPhotosPage'));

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

export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AuthGate>
          <PanelProvider>
            <Suspense fallback={null}>
              <Routes>
                <Route element={<Shell />}>
                  <Route index element={<TodayPage />} />
                  <Route path="train" element={<TrainPage />} />
                  <Route path="train/blocks/new" element={<BlockBuilderPage />} />
                  <Route path="train/blocks/:id/edit" element={<BlockBuilderPage />} />
                  <Route path="trends" element={<TrendsPage />} />
                  <Route path="trends/photos" element={<BodyPhotosPage />} />
                  <Route path="you/coach" element={<ContextPage />} />
                  <Route path="you/coach/:sectionId" element={<ContextPage />} />
                  <Route path="you/history" element={<HistoryPage />} />
                  <Route path="you/settings" element={<SettingsPage />} />
                  <Route path="*" element={<NotFound />} />
                </Route>
              </Routes>
            </Suspense>
          </PanelProvider>
        </AuthGate>
      </BrowserRouter>
    </QueryClientProvider>
  );
}
