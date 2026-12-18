import { useState, type FormEvent } from 'react';
import { authRequest } from './api';

type Props = { onLogin: (token: string, username: string) => void };

export default function Login({ onLogin }: Props) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [message, setMessage] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setMessage('');
    setBusy(true);
    try {
      if (mode === 'register') {
        await authRequest('register', username, password);
      }
      const { token } = await authRequest('login', username, password);
      onLogin(token, username);
    } catch (err) {
      setMessage((err as Error).message);
      setBusy(false);
    }
  }

  function switchMode() {
    setMode(mode === 'login' ? 'register' : 'login');
    setMessage('');
  }

  return (
    <div className="login-wrap">
      <section className="login-hero">
        <div className="logo">🍔 Campus<span>Eats</span></div>
        <h1>Hungry between classes?</h1>
        <p>Order from the campus canteen, follow your order live and pick it up when it is ready.</p>
        <div className="foods">🍕🥗🍝🌯🥞</div>
      </section>
      <section className="login-panel">
        <form className="login-form" onSubmit={submit}>
          <h2>{mode === 'login' ? 'Welcome back 👋' : 'Create an account'}</h2>
          <p className="hint">{mode === 'login' ? 'Log in to place an order.' : 'It takes ten seconds.'}</p>
          <label className="field">
            Username
            <input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" required />
          </label>
          <label className="field">
            Password
            <input type="password" value={password} onChange={(e) => setPassword(e.target.value)}
                   autoComplete={mode === 'login' ? 'current-password' : 'new-password'} required />
          </label>
          {message && <div className="alert" role="alert">⚠️ {message}</div>}
          <button className="btn btn-block" type="submit" disabled={busy}>
            {busy ? 'Please wait…' : mode === 'login' ? 'Log in' : 'Register and log in'}
          </button>
          <p className="switch">
            {mode === 'login' ? 'No account yet? ' : 'Already registered? '}
            <button type="button" onClick={switchMode}>{mode === 'login' ? 'Register' : 'Log in'}</button>
          </p>
        </form>
      </section>
    </div>
  );
}
