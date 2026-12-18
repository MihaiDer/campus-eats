import { Component, type ReactNode } from 'react';

// Shown when a remote cannot be loaded (for example its container is down)
export default class ErrorBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  render() {
    return this.state.failed ? <p className="error">⚠️ This part of the page could not be loaded.</p> : this.props.children;
  }
}
