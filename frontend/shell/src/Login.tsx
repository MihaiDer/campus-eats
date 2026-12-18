import { useState, type FormEvent } from 'react';
import { authRequest } from './api';

type Props = { onLogin: (token: string, username: string) => void };

export default function Login({ onLogin }: Props) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [message, setMessage] = useState('');

  async function submit(e: FormEvent) {
    e.preventDefault();
    setMessage('');
    try {
      if (mode === 'register') {
        await authRequest('register', username, password);
      }
      const { token } = await authRequest('login', username, password);
      onLogin(token, username);
    } catch (err) {
      setMessage((err as Error).message);
    }
  }

  return (
    <form className="card login" onSubmit={submit}>
      <h2>{mode === 'login' ? '🔑 Log in' : '📝 Register'}</h2>
      <input placeholder="Username" value={username} onChange={(e) => setUsername(e.target.value)} required />
      <input placeholder="Password" type="password" value={password}
             onChange={(e) => setPassword(e.target.value)} required />
      <button type="submit">{mode === 'login' ? 'Log in' : 'Create account'}</button>
      {message && <p className="error">⚠️ {message}</p>}
      <button type="button" className="link" onClick={() => setMode(mode === 'login' ? 'register' : 'login')}>
        {mode === 'login' ? 'No account? Register' : 'Have an account? Log in'}
      </button>
    </form>
  );
}
