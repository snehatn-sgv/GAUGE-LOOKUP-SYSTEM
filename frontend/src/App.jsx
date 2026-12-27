import { useCallback, useEffect, useState } from 'react'
import GaugeSearchForm from './components/GaugeSearchForm.jsx'
import ResultsTable from './components/ResultsTable.jsx'
import { getApiStatus, getGaugeSheets, searchGauge } from './services/gaugeApi.js'
import './App.css'

function defaultGaugeType(sheetNames) {
  return (
    sheetNames.find((name) => name.trim().toUpperCase() === 'PLUG GUAGE') ||
    sheetNames.find((name) => name.trim().toUpperCase() === 'PLUG GAUGE') ||
    sheetNames[0] ||
    ''
  )
}

function App() {
  const [gaugeType, setGaugeType] = useState('')
  const [gaugeTypes, setGaugeTypes] = useState([])
  const [sheetsLoading, setSheetsLoading] = useState(true)
  const [sheetsError, setSheetsError] = useState('')
  const [sheetsRefreshCount, setSheetsRefreshCount] = useState(0)
  const [idNumber, setIdNumber] = useState('')
  const [description, setDescription] = useState('')
  const [records, setRecords] = useState([])
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [searched, setSearched] = useState(false)
  const [connection, setConnection] = useState('checking')
  const [connectionTimestamp, setConnectionTimestamp] = useState('')

  const refreshStatus = useCallback(async () => {
    try {
      const { data } = await getApiStatus()
      setConnection(data.available ? 'connected' : 'unavailable')
      setConnectionTimestamp(data.lastModified ? new Date(data.lastModified).toLocaleString() : '')
    } catch {
      setConnection('unavailable')
      setConnectionTimestamp('')
    }
  }, [])

  useEffect(() => {
    let active = true
    getApiStatus()
      .then(({ data }) => {
        if (active) {
          setConnection(data.available ? 'connected' : 'unavailable')
          setConnectionTimestamp(data.lastModified ? new Date(data.lastModified).toLocaleString() : '')
        }
      })
      .catch(() => {
        if (active) {
          setConnection('unavailable')
          setConnectionTimestamp('')
        }
      })
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    let active = true
    getGaugeSheets()
      .then(({ data }) => {
        if (!Array.isArray(data) || data.some((name) => typeof name !== 'string')) {
          throw new Error('The backend returned an invalid worksheet list.')
        }
        if (data.length === 0) {
          throw new Error('The workbook does not contain any worksheets.')
        }
        if (active) {
          setGaugeTypes(data)
          setGaugeType((current) => data.includes(current) ? current : defaultGaugeType(data))
        }
      })
      .catch((requestError) => {
        if (active) {
          setGaugeTypes([])
          setGaugeType('')
          setSheetsError(
            requestError.response?.data?.message ||
              requestError.message ||
              'Unable to load worksheets from the workbook.',
          )
        }
      })
      .finally(() => {
        if (active) setSheetsLoading(false)
      })
    return () => {
      active = false
    }
  }, [sheetsRefreshCount])

  async function handleSearch(event) {
    event.preventDefault()
    const trimmedId = idNumber.trim()
    const trimmedDescription = description.trim()
    if (!gaugeType) {
      setError('Select a worksheet before searching.')
      setRecords([])
      setSearched(false)
      return
    }
    if (!trimmedId && !trimmedDescription) {
      setError('Enter an ID number or instrument description.')
      setRecords([])
      setSearched(false)
      return
    }

    setLoading(true)
    setError('')
    setRecords([])
    setSearched(true)
    try {
      const { data } = await searchGauge(gaugeType, trimmedId, trimmedDescription)
      setRecords(data)
      setConnection('connected')
      refreshStatus()
    } catch (requestError) {
      const status = requestError.response?.status
      if (status === 404) {
        setSearched(true)
      } else {
        setError(
          requestError.response?.data?.message ||
            'Unable to search the gauge register. Check the backend and workbook configuration.',
        )
      }
      if (!requestError.response) setConnection('unavailable')
    } finally {
      setLoading(false)
    }
  }

  function handleClear() {
    setGaugeType(defaultGaugeType(gaugeTypes))
    setIdNumber('')
    setDescription('')
    setRecords([])
    setError('')
    setSearched(false)
  }

  function handleRefreshSheets() {
    setSheetsLoading(true)
    setSheetsError('')
    setSheetsRefreshCount((count) => count + 1)
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="brand-lockup" aria-label="Bliss Aerospace Components">
          <div className="brand-mark" aria-hidden="true">
            <span />
            <span />
            <span />
          </div>
          <div className="brand-copy">
            <strong>BLISS AEROSPACE</strong>
            <span>COMPONENTS PVT. LTD.</span>
          </div>
        </div>
        <div className={`connection connection--${connection}`} role="status">
          <span className="connection-dot" />
          <span>
            {connection === 'checking'
              ? 'Checking workbook'
              : connection === 'connected'
                ? `Workbook ready${connectionTimestamp ? ` · updated ${connectionTimestamp}` : ''}`
                : 'Workbook unavailable'}
          </span>
        </div>
      </header>

      <main>
        <section className="hero">
          <div className="hero-copy">
            <p className="eyebrow"><span /> QUALITY SYSTEMS&nbsp; / &nbsp;TOOLING</p>
            <h1>Gauge Master <span>Search</span></h1>
            <p className="hero-description">
              Find gauge records and their calibration certificates from the master register.
            </p>
          </div>
          <div className="hero-index" aria-hidden="true">
            <span>GMS</span>
            <strong>01</strong>
            <i />
          </div>
        </section>

        <section className="search-panel" aria-labelledby="search-title">
          <div className="panel-heading">
            <div className="section-index">01</div>
            <div>
              <p className="eyebrow">MASTER REGISTER</p>
              <h2 id="search-title">Search gauge details</h2>
            </div>
          </div>
          <GaugeSearchForm
            gaugeType={gaugeType}
            gaugeTypes={gaugeTypes}
            idNumber={idNumber}
            description={description}
            loading={loading}
            sheetsLoading={sheetsLoading}
            sheetsError={sheetsError}
            onGaugeTypeChange={setGaugeType}
            onIdNumberChange={setIdNumber}
            onDescriptionChange={setDescription}
            onSearch={handleSearch}
            onClear={handleClear}
            onRefreshSheets={handleRefreshSheets}
          />
        </section>

        <section className="results-section" aria-live="polite">
          <div className="results-heading">
            <div>
              <p className="eyebrow">RECORD OUTPUT</p>
              <h2>Gauge information</h2>
            </div>
            {records.length > 0 && (
              <span className="result-count">
                <span className="result-count-dot" /> {records.length} MATCHING {records.length === 1 ? 'RECORD' : 'RECORDS'}
              </span>
            )}
          </div>

          {loading && (
            <div className="state-card" role="status">
              <span className="spinner" />
              <div><strong>Searching register</strong><span>Looking up the entered search criteria…</span></div>
            </div>
          )}
          {!loading && error && (
            <div className="state-card state-card--error" role="alert">
              <span className="state-icon">!</span>
              <div><strong>Search could not be completed</strong><span>{error}</span></div>
              <button className="text-button" type="button" onClick={refreshStatus}>Retry connection</button>
            </div>
          )}
          {!loading && !error && records.length > 0 && <ResultsTable records={records} />}
          {!loading && !error && records.length === 0 && searched && (
            <div className="state-card state-card--empty">
              <span className="state-icon">?</span>
              <div><strong>No matching gauge found</strong><span>Check the gauge type, ID number, or description, then search again.</span></div>
            </div>
          )}
          {!loading && !error && records.length === 0 && !searched && (
            <div className="empty-placeholder">
              <div className="placeholder-icon" aria-hidden="true">
                <svg viewBox="0 0 48 48" fill="none">
                  <circle cx="21" cy="21" r="13" />
                  <path d="m31 31 10 10M16 21h10M21 16v10" />
                </svg>
              </div>
              <strong>Ready when you are</strong>
              <span>Search by ID number, instrument description, or both.</span>
            </div>
          )}
        </section>
      </main>

      <footer className="footer">
        <span>BLISS AEROSPACE COMPONENTS PVT. LTD.</span>
        <span>GAUGE MASTER SEARCH <i /> QUALITY &amp; PRECISION</span>
      </footer>
    </div>
  )
}

export default App
