const FormField = ({
  label,
  name,
  type = "text",
  value,
  onChange,
  placeholder,
  required = false,
  error,
  options = [],
  rows = 3,
  className = ""
}) => {
  const inputClasses = `field-input ${className}`;
  const renderInput = () => {
    switch (type) {
      case "textarea":
        return <textarea
          id={name}
          name={name}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder={placeholder}
          required={required}
          rows={rows}
          className={inputClasses}
        />;
      case "select":
        return <select
          id={name}
          name={name}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          required={required}
          className={inputClasses}
        >
            <option value="">Select an option</option>
            {options.map((option) => <option key={option.value} value={option.value}>
                {option.label}
              </option>)}
          </select>;
      default:
        return <input
          id={name}
          name={name}
          type={type}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder={placeholder}
          required={required}
          className={inputClasses}
        />;
    }
  };
  return <div className="mb-4">
      <label htmlFor={name} className="field-label">
        {label}
        {required && <span className="ml-1 text-rose-500" aria-hidden="true">*</span>}
      </label>
      {renderInput()}
      {error && <p className="field-error" role="alert">{error}</p>}
    </div>;
};
const Form = ({ children, onSubmit, className = "" }) => {
  return <form onSubmit={onSubmit} className={className}>
      {children}
    </form>;
};
var Form_default = Form;
export {
  Form,
  FormField,
  Form_default as default
};
