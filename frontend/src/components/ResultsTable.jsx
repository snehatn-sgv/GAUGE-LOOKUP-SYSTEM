import { apiBaseUrl } from '../services/gaugeApi.js'

function ResultsTable({ records }) {
  const firstRecord = records[0]

  return (
    <div className="record-card">
      <div className="record-meta">
        <div className="record-meta-left">
          <span className="record-chip">{firstRecord.type}</span>
          <small>
            {firstRecord.worksheet} &nbsp;·&nbsp; {records.length === 1
              ? `ID ${firstRecord.id}`
              : `${records.length} matching records`}
          </small>
        </div>
      </div>
      <div className="table-scroll">
        <table className="record-table">
          <thead>
            <tr>
              {firstRecord.columns.map((column, index) => <th key={`${column.name}-${index}`}>{column.name}</th>)}
              <th>CERTIFICATE</th>
            </tr>
          </thead>
          <tbody>
            {records.map((record, recordIndex) => {
              const certificateHref = record.certificateUrl
                ? new URL(record.certificateUrl, `${apiBaseUrl}/`).toString()
                : null

              return (
                <tr key={`${record.worksheet}-${record.id}-${recordIndex}`}>
                  {record.columns.map((column, columnIndex) => (
                    <td className={column.value === '' ? 'blank-value' : ''} key={`${column.name}-${columnIndex}`}>
                      {column.value === '' ? '—' : column.value}
                    </td>
                  ))}
                  <td>
                    {certificateHref ? (
                      <a
                        className="certificate-link"
                        href={certificateHref}
                        target="_blank"
                        rel="noreferrer"
                      >
                        VIEW PDF
                      </a>
                    ) : (
                      <span className="certificate-unavailable" title={record.certificateMessage || ''}>
                        PDF NOT LINKED
                      </span>
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
      <div className="table-hint">Scroll horizontally to view all register columns.</div>
    </div>
  )
}

export default ResultsTable
