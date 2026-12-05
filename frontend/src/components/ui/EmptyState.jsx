import { twMerge } from "tailwind-merge";
import { Inbox } from "lucide-react";

/**
 * Consistent empty state: icon tile + title + optional description/actions.
 */
const EmptyState = ({ icon: Icon = Inbox, title, description, action, className = "" }) => (
  <div className={twMerge("empty-state", className)}>
    <div className="empty-state-icon">
      <Icon className="h-6 w-6" aria-hidden="true" />
    </div>
    {title && <h3 className="text-base font-bold text-slate-900">{title}</h3>}
    {description && <p className="mt-1 max-w-sm text-sm font-medium text-slate-500">{description}</p>}
    {action && <div className="mt-5">{action}</div>}
  </div>
);

export default EmptyState;
