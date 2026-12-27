function GaugeSearchForm({
  gaugeType,
  gaugeTypes,
  idNumber,
  description,
  loading,
  sheetsLoading,
  sheetsError,
  onGaugeTypeChange,
  onIdNumberChange,
  onDescriptionChange,
  onSearch,
  onClear,
  onRefreshSheets,
}) {
  return (
    <form className="search-form" onSubmit={onSearch}>
      <div className="field">
        <label htmlFor="gauge-type">GAUGE TYPE</label>
        <select
          id="gauge-type"
          value={gaugeType}
          onChange={(event) => onGaugeTypeChange(event.target.value)}
          disabled={loading || sheetsLoading || gaugeTypes.length === 0}
        >
          {sheetsLoading && <option value="">Loading worksheets...</option>}
          {!sheetsLoading && gaugeTypes.length === 0 && (
            <option value="">No worksheets available</option>
          )}
          {gaugeTypes.map((sheetName) => (
            <option key={sheetName} value={sheetName}>{sheetName}</option>
          ))}
        </select>
        <div className="worksheet-actions">
          {sheetsError && <span role="alert">{sheetsError}</span>}
          <button
            type="button"
            onClick={onRefreshSheets}
            disabled={loading || sheetsLoading}
            aria-label="Refresh worksheet list"
          >
            {sheetsLoading ? 'Loading worksheets...' : sheetsError ? 'Retry' : 'Refresh list'}
          </button>
        </div>
      </div>
      <div className="field">
        <label htmlFor="gauge-id">ID NUMBER</label>
        <div className="input-wrap">
          <input
            id="gauge-id"
            type="text"
            value={idNumber}
            onChange={(event) => onIdNumberChange(event.target.value)}
            placeholder="Enter gauge ID number"
            autoComplete="off"
          />
          <span className="input-suffix">ID</span>
        </div>
      </div>
      <div className="field field-description">
        <label htmlFor="gauge-description">DESCRIPTION OF INSTRUMENT</label>
        <input
          id="gauge-description"
          type="text"
          value={description}
          onChange={(event) => onDescriptionChange(event.target.value)}
          placeholder="Search instrument description"
          autoComplete="off"
        />
      </div>
      <div className="form-actions">
        <button
          className="button button-primary"
          type="submit"
          disabled={loading || sheetsLoading || gaugeTypes.length === 0}
        >
          <svg viewBox="0 0 20 20" aria-hidden="true">
            <circle cx="8.5" cy="8.5" r="5.5" />
            <path d="m13 13 4 4" />
          </svg>
          {loading ? 'SEARCHING' : 'SHOW DATA'}
        </button>
        <button className="button button-secondary" type="button" onClick={onClear} disabled={loading}>
          CLEAR
        </button>
      </div>
    </form>
  )
}

export default GaugeSearchForm
