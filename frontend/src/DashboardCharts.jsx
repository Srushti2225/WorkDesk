import React from 'react';
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  Tooltip,
  CartesianGrid
} from 'recharts';

export default function DashboardCharts({ charts }) {
  return (
    <section className="charts-grid">
      <div className="panel chart-panel">
        <div className="panel-head">
          <div>
            <h2>Tickets by status</h2>
            <p>Current request distribution</p>
          </div>
        </div>
        <div className="chart">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={charts.byStatus} margin={{ top: 8, right: 8, left: -24, bottom: 0 }}>
              <CartesianGrid stroke="#31505b" vertical={false} />
              <XAxis
                dataKey="name"
                tickFormatter={nice}
                tick={{ fontSize: 12, fill: '#b4c8cb' }}
                axisLine={false}
                tickLine={false}
              />
              <YAxis
                allowDecimals={false}
                tick={{ fontSize: 12, fill: '#b4c8cb' }}
                axisLine={false}
                tickLine={false}
              />
              <Tooltip
                contentStyle={{
                  background: '#112a35',
                  border: '1px solid #3b5d65',
                  borderRadius: 10,
                  color: '#eef7f6'
                }}
              />
              <Bar dataKey="value" fill="#85e4b2" radius={[5, 5, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </div>
      </div>

      <div className="panel chart-panel">
        <div className="panel-head">
          <div>
            <h2>Tickets by priority</h2>
            <p>Where support attention is needed</p>
          </div>
        </div>
        <div className="chart">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={charts.byPriority} margin={{ top: 8, right: 8, left: -24, bottom: 0 }}>
              <CartesianGrid stroke="#31505b" vertical={false} />
              <XAxis
                dataKey="name"
                tickFormatter={nice}
                tick={{ fontSize: 12, fill: '#b4c8cb' }}
                axisLine={false}
                tickLine={false}
              />
              <YAxis
                allowDecimals={false}
                tick={{ fontSize: 12, fill: '#b4c8cb' }}
                axisLine={false}
                tickLine={false}
              />
              <Tooltip
                contentStyle={{
                  background: '#112a35',
                  border: '1px solid #3b5d65',
                  borderRadius: 10,
                  color: '#eef7f6'
                }}
              />
              <Bar dataKey="value" fill="#9abfff" radius={[5, 5, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </div>
      </div>

      <div className="panel workload-panel">
        <div className="panel-head">
          <div>
            <h2>Agent workload</h2>
            <p>Active and resolved tickets by agent</p>
          </div>
        </div>
        {charts.workload.length ? (
          charts.workload.map(a => (
            <div className="workload-row" key={a.name}>
              <span>{a.name}</span>
              <span className="workload-counts">
                <strong>{a.assigned} active</strong>
                <strong>{a.resolved} resolved</strong>
              </span>
            </div>
          ))
        ) : (
          <div className="muted">No agents yet.</div>
        )}
      </div>
    </section>
  );
}

const nice = s =>
  String(s || '')
    .replaceAll('_', ' ')
    .toLowerCase()
    .replace(/\b\w/g, x => x.toUpperCase());
