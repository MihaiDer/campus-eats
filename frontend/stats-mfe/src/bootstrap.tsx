import { createRoot } from 'react-dom/client';

// Standalone page of the remote (http://localhost:3002); the app itself is the shell on port 3000
createRoot(document.getElementById('root')!).render(
  <p>stats-mfe remote. Open the app at <a href="http://localhost:3000">http://localhost:3000</a>.</p>,
);
