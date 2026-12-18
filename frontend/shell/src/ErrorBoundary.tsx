import { Component, type ReactNode } from 'react';

// Shown when a remote cannot be loaded (for example its container is down)
export default class ErrorBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  render() {
    if (!this.state.failed) return this.props.children;
    return (
      <div className="state state-error">
        <span className="state-emoji">🔌</span>
        <div className="state-title">This part of the app could not be loaded</div>
        <p>Its server may be restarting. Try again in a moment.</p>
        <button className="btn" onClick={() => window.location.reload()}>Reload</button>
      </div>
    );
  }
}
