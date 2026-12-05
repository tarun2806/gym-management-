import { useEffect } from "react";
import { X } from "lucide-react";
const Modal = ({
  isOpen,
  onClose,
  title,
  children,
  size = "md",
  closeOnOverlayClick = true,
  showCloseButton = true,
  className = ""
}) => {
  useEffect(() => {
    const handleEscape = (event) => {
      if (event.key === "Escape") {
        onClose();
      }
    };
    if (isOpen) {
      document.addEventListener("keydown", handleEscape);
      document.body.style.overflow = "hidden";
    }
    return () => {
      document.removeEventListener("keydown", handleEscape);
      document.body.style.overflow = "unset";
    };
  }, [isOpen, onClose]);
  if (!isOpen) return null;
  const sizeClasses = {
    sm: "max-w-md",
    md: "max-w-lg",
    lg: "max-w-2xl",
    xl: "max-w-4xl",
    full: "max-w-full mx-4"
  };
  const handleOverlayClick = (e) => {
    if (closeOnOverlayClick && e.target === e.currentTarget) {
      onClose();
    }
  };
  return <div className="modal-overlay" onClick={handleOverlayClick} role="dialog" aria-modal="true" aria-label={typeof title === "string" ? title : undefined}>
      <div className={`modal-panel ${sizeClasses[size]} ${className}`}>
        {
    /* Header */
  }
        {(title || showCloseButton) && <div className="flex items-center justify-between gap-4 border-b border-slate-100 px-6 py-5">
            {title && <h3 className="text-lg font-bold tracking-tight text-slate-900">{title}</h3>}
            {showCloseButton && <button
    onClick={onClose}
    className="rounded-xl p-2 text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700"
    aria-label="Close dialog"
  >
                <X className="h-5 w-5" />
              </button>}
          </div>}

        {
    /* Content */
  }
        <div className="p-6">{children}</div>
      </div>
    </div>;
};
var Modal_default = Modal;
export {
  Modal_default as default
};
