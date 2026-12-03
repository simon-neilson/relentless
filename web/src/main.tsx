// First, before the router reads the address: the return from a Microsoft or Apple sign-in.
import './auth/browserReturn';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import '@fontsource-variable/inter';
import '@fontsource-variable/space-grotesk';
import './styles/tokens.css';
import './styles/global.css';
import { App } from './App';
import { reloadForNewBuild } from './lib/newBuild';

// A screen's code from before a deploy is gone: reload once for the new build, rather than fail.
window.addEventListener('vite:preloadError', (event) => {
  if (reloadForNewBuild()) event.preventDefault();
});

const root = document.getElementById('root');
if (!root) throw new Error('No #root element');
createRoot(root).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
