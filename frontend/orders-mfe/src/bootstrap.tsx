import { createRoot } from 'react-dom/client';

// Standalone page of the remote (http://localhost:3001); the app itself is the shell on port 3000
createRoot(document.getElementById('root')!).render(
  <p>orders-mfe remote. Open the app at <a href="http://localhost:3000">http://localhost:3000</a>.</p>,
);
