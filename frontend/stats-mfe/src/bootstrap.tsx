import { createRoot } from 'react-dom/client';
import Hello from './Hello';

// Standalone page of the remote (http://localhost:3002); the shell uses the exposed modules instead
createRoot(document.getElementById('root')!).render(<Hello />);
