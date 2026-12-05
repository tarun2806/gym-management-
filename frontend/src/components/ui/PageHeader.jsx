import { twMerge } from "tailwind-merge";

/**
 * Consistent page header: title + subtitle on the left, actions on the right.
 * `eyebrow` renders a small uppercase kicker above the title.
 */
const PageHeader = ({ title, subtitle, eyebrow, actions, className = "" }) => (
  <div className={twMerge("page-header", className)}>
    <div className="min-w-0">
      {eyebrow && <p className="mb-1.5 text-[11px] font-bold uppercase tracking-[0.12em] text-brand-600">{eyebrow}</p>}
      <h1 className="page-title truncate sm:whitespace-normal">{title}</h1>
      {subtitle && <p className="page-subtitle">{subtitle}</p>}
    </div>
    {actions && <div className="flex shrink-0 flex-wrap items-center gap-3">{actions}</div>}
  </div>
);

export default PageHeader;
