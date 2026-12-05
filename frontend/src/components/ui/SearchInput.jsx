import { Search, Filter } from "lucide-react";
const SearchInput = ({
  value,
  onChange,
  placeholder = "Search...",
  filters,
  selectedFilter,
  onFilterChange,
  className = ""
}) => {
  return <div className={`flex flex-col gap-3 sm:flex-row ${className}`}>
      <div className="flex-1">
        <div className="relative">
          <Search className="absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input
    type="text"
    placeholder={placeholder}
    value={value}
    onChange={(e) => onChange(e.target.value)}
    className="field-input pl-10"
  />
        </div>
      </div>

      {filters && onFilterChange && <div className="flex items-center gap-2">
          <Filter className="h-4 w-4 shrink-0 text-slate-400" />
          <select
    value={selectedFilter}
    onChange={(e) => onFilterChange(e.target.value)}
    className="field-input w-auto appearance-none pr-8"
  >
            {filters.map((filter) => <option key={filter.value} value={filter.value}>
                {filter.label}
              </option>)}
          </select>
        </div>}
    </div>;
};
var SearchInput_default = SearchInput;
export {
  SearchInput_default as default
};
