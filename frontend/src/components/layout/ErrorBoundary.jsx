import { Component } from "react";
class ErrorBoundary extends Component {
  constructor(props) {
    super(props);
    this.state = { hasError: false };
  }
  static getDerivedStateFromError(error) {
    return { hasError: true, error };
  }
  componentDidCatch(error, errorInfo) {
    // Diagnostic context for triage — route + error type + HTTP status only.
    // Never log tokens, credentials, request bodies or component props.
    const route = typeof window !== "undefined" ? window.location.hash || window.location.pathname : "";
    console.error("ErrorBoundary caught an error:", {
      route,
      error: error?.name || "Error",
      message: error?.message || "",
      status: error?.status ?? null,
      componentStack: errorInfo?.componentStack?.slice(0, 500) || ""
    });
  }
  render() {
    if (this.state.hasError) {
      return <div className="min-h-screen flex items-center justify-center bg-slate-50">
          <div className="bg-white p-8 rounded-xl shadow-sm max-w-md w-full">
            <h2 className="text-xl font-bold text-slate-800 mb-4">Something went wrong</h2>
            <p className="text-slate-600 mb-4">An unexpected error occurred. Please refresh the page.</p>
            <button
        onClick={() => window.location.reload()}
        className="w-full bg-brand-600 text-white py-2 px-4 rounded-lg hover:bg-brand-700 transition"
      >
              Refresh Page
            </button>
          </div>
        </div>;
    }
    return this.props.children;
  }
}
export {
  ErrorBoundary
};
