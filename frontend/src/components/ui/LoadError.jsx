import { twMerge } from "tailwind-merge";
import { AlertTriangle } from "lucide-react";
import Button from "./Button";

/**
 * Error state for failed data loads — distinct from EmptyState so a broken
 * request can never masquerade as an empty dataset. Offers a retry action.
 */
const LoadError = ({ title = "Couldn't load data", description = "The server didn't respond correctly. Check your connection and try again.", onRetry, retrying = false, className = "" }) => (
  <div className={twMerge("empty-state", className)} role="alert">
    <div className="empty-state-icon bg-rose-50 text-rose-500">
      <AlertTriangle className="h-6 w-6" aria-hidden="true" />
    </div>
    <h3 className="text-base font-bold text-slate-900">{title}</h3>
    <p className="mt-1 max-w-sm text-sm font-medium text-slate-500">{description}</p>
    {onRetry && <div className="mt-5">
      <Button variant="outline" onClick={onRetry} loading={retrying}>Retry</Button>
    </div>}
  </div>
);

export default LoadError;
