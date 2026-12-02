import React, { Suspense, lazy, useEffect, useState } from 'react';
import { Link, NavLink, Route, Routes, useLocation, useNavigate, useParams } from 'react-router-dom';
import axios from 'axios';
import {
  Activity,
  ArrowUpRight,
  Ban,
  ChevronRight,
  Clock3,
  Filter,
  LayoutDashboard,
  LifeBuoy,
  LogOut,
  Menu,
  Pencil,
  Plus,
  Search,
  Send,
  Ticket,
  Users,
  X
} from 'lucide-react';

const DashboardCharts = lazy(() => import('./DashboardCharts'));
const api = axios.create({ baseURL: import.meta.env.VITE_API_URL || 'http://localhost:8080/api' });

api.interceptors.request.use(config => {
  const token = localStorage.getItem('token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

api.interceptors.response.use(
  response => response,
  error => {
    const path = error.config?.url || '';
    if (error.response?.status === 401 && !path.includes('/auth/login') && !path.includes('/auth/register')) {
      localStorage.clear();
      if (window.location.pathname !== '/login') window.location.replace('/login');
    }
    return Promise.reject(error);
  }
);

const nice = value =>
  String(value || '')
    .replaceAll('_', ' ')
    .toLowerCase()
    .replace(/\b\w/g, c => c.toUpperCase());

const PASSWORD_PATTERN = '(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[^A-Za-z0-9]).{8,}';

export default function App() {
  const [user, setUser] = useState(() => JSON.parse(localStorage.getItem('user') || 'null'));
  const [navOpen, setNavOpen] = useState(false);
  const [logoutOpen, setLogoutOpen] = useState(false);
  const navigate = useNavigate();

  useEffect(() => {
    if (localStorage.getItem('token')) {
      api
        .get('/auth/me')
        .then(({ data }) => {
          setUser(data);
          localStorage.setItem('user', JSON.stringify(data));
        })
        .catch(() => {
          localStorage.clear();
          setUser(null);
        });
    }
  }, []);

  const saveUser = nextUser => {
    setUser(nextUser);
    localStorage.setItem('user', JSON.stringify(nextUser));
  };

  const signOut = () => {
    setLogoutOpen(true);
  };

  const confirmSignOut = () => {
    api.post('/auth/logout').catch(() => {});
    localStorage.clear();
    setUser(null);
    setLogoutOpen(false);
    navigate('/login');
  };

  useEffect(() => {
    if (!logoutOpen) return;
    const closeOnEscape = event => {
      if (event.key === 'Escape') setLogoutOpen(false);
    };
    document.body.style.overflow = 'hidden';
    window.addEventListener('keydown', closeOnEscape);
    return () => {
      document.body.style.overflow = '';
      window.removeEventListener('keydown', closeOnEscape);
    };
  }, [logoutOpen]);

  return (
    <div className="shell">
      {user && (
        <>
          <aside className={navOpen ? 'sidebar open' : 'sidebar'}>
            <div className="brand">
              <span className="brand-icon">
                <LifeBuoy size={20} />
              </span>
              <span>
                work<span className="brand-light">desk</span>
              </span>
              <button className="mobile-close" onClick={() => setNavOpen(false)}>
                ×
              </button>
            </div>
            <div className="workspace-label">WORKSPACE</div>
            <nav>
              <NavLink to="/" end>
                <LayoutDashboard />
                Overview
              </NavLink>
              <NavLink to="/tickets">
                <Ticket />
                Tickets
              </NavLink>
              {user.role === 'EMPLOYEE' && (
                <NavLink to="/create">
                  <Plus />
                  New ticket
                </NavLink>
              )}
              <NavLink to="/profile">
                <Users />
                My profile
              </NavLink>
              {user.role === 'ADMIN' && (
                <NavLink to="/users">
                  <Users />
                  People
                </NavLink>
              )}
            </nav>
            <div className="sidebar-bottom">
              <span className="online-dot" />
              All systems operational
            </div>
          </aside>
          <div className="scrim" onClick={() => setNavOpen(false)} />
        </>
      )}

      <main className={user ? 'main' : 'main full'}>
        {user && (
          <header className="topbar">
            <button
              className="menu-button"
              onClick={() => setNavOpen(!navOpen)}
              aria-label="Toggle navigation"
            >
              <Menu />
            </button>
            <div className="crumb">
              <span className="crumb-workspace">Workspace</span>
              <ChevronRight className="crumb-chevron" size={15} />
              <strong>Help desk</strong>
            </div>
            <div className="profile">
              <div className="avatar">{user.name?.[0]}</div>
              <div className="profile-copy">
                <strong>{user.name}</strong>
                <span>{nice(user.role)}</span>
              </div>
              <button className="logout" title="Sign out" onClick={signOut}>
                <LogOut size={18} />
              </button>
            </div>
          </header>
        )}

        <div className="content">
          {user && (
            <div className="mobile-crumb">
              <span className="crumb-workspace">Workspace</span>
              <ChevronRight className="crumb-chevron" size={14} />
              <strong>Help desk</strong>
            </div>
          )}
          <Routes>
            <Route path="/login" element={<Auth key="login" login={saveUser} />} />
            <Route path="/register" element={<Auth key="register" login={saveUser} register />} />
            <Route path="/register-organization" element={<Auth key="register-organization" login={saveUser} registerOrg />} />
            <Route path="/setup" element={<Auth key="setup" login={saveUser} setup />} />
            {user ? (
              <>
                <Route path="/" element={<Dashboard user={user} />} />
                <Route path="/tickets" element={<TicketList user={user} />} />
                <Route
                  path="/create"
                  element={user.role === 'EMPLOYEE' ? <TicketForm /> : <Dashboard user={user} />}
                />
                <Route path="/tickets/:id" element={<TicketPage user={user} />} />
                <Route
                  path="/users"
                  element={user.role === 'ADMIN' ? <UsersPage user={user} /> : <Dashboard user={user} />}
                />
                <Route path="/profile" element={<Profile user={user} onUpdate={saveUser} />} />
                <Route path="*" element={<NotFound />} />
              </>
            ) : (
              <Route path="*" element={<Auth login={saveUser} register={false} />} />
            )}
          </Routes>
        </div>
      </main>

      {logoutOpen && (
        <div
          className="modal-backdrop"
          role="presentation"
          onMouseDown={event => {
            if (event.target === event.currentTarget) setLogoutOpen(false);
          }}
        >
          <section
            className="confirm-dialog"
            role="dialog"
            aria-modal="true"
            aria-labelledby="signout-title"
            aria-describedby="signout-description"
          >
            <div className="confirm-icon">
              <LogOut size={21} />
            </div>
            <div className="confirm-copy">
              <span className="confirm-kicker">WORKDESK SESSION</span>
              <h2 id="signout-title">Are you sure you want to sign out?</h2>
              <p id="signout-description">You can sign back in anytime with your work account.</p>
            </div>
            <div className="confirm-actions">
              <button className="secondary-button" autoFocus onClick={() => setLogoutOpen(false)}>
                Stay signed in
              </button>
              <button className="danger-button" onClick={confirmSignOut}>
                <LogOut size={16} />
                Sign out
              </button>
            </div>
          </section>
        </div>
      )}
    </div>
  );
}

function Auth({ login, register = false, registerOrg = false, setup = false }) {
  const isRegistering = register;
  const isOrgRegistration = registerOrg;
  const isAccountCreation = isRegistering || isOrgRegistration || setup;
  const location = useLocation();
  const [error, setError] = useState('');
  const [message, setMessage] = useState(() => (!isAccountCreation ? location.state?.message || '' : ''));
  const [busy, setBusy] = useState(false);
  const [setupAvailable, setSetupAvailable] = useState(null);
  const [setupCheckFailed, setSetupCheckFailed] = useState(false);
  const [setupResult, setSetupResult] = useState(null);
  const navigate = useNavigate();

  useEffect(() => {
    setError('');
    setMessage(!isAccountCreation ? location.state?.message || '' : '');
    if (!setup) {
      setSetupResult(null);
    } else {
      setSetupCheckFailed(false);
      api
        .get('/auth/setup-status')
        .then(({ data }) => setSetupAvailable(data.available))
        .catch(() => setSetupCheckFailed(true));
    }
  }, [setup, isAccountCreation, location.state]);

  const submit = async event => {
    event.preventDefault();
    if (busy) return;
    setBusy(true);
    setError('');
    setMessage('');
    const form = event.currentTarget;
    try {
      if (setup) {
        const { data } = await api.post('/auth/setup-admin', {
          name: form.elements.namedItem('name').value,
          email: form.elements.namedItem('email').value,
          organizationName: form.elements.namedItem('organizationName').value,
          password: form.elements.namedItem('password').value,
          setupKey: form.elements.namedItem('setupKey').value
        });
        setSetupResult(data.organization);
        return;
      }
      if (isOrgRegistration) {
        const organizationName = form.elements.namedItem('organizationName').value.trim();
        const adminName = form.elements.namedItem('adminName').value.trim();
        const adminEmail = form.elements.namedItem('adminEmail').value.trim();
        const password = form.elements.namedItem('password').value;
        const confirmPassword = form.elements.namedItem('confirmPassword').value;
        if (organizationName.length < 2) {
          setError('Organization name must be at least 2 characters.');
          return;
        }
        if (adminName.length < 2) {
          setError('Admin full name must be at least 2 characters.');
          return;
        }
        if (password !== confirmPassword) {
          setError('Passwords do not match.');
          return;
        }
        const { data } = await api.post('/auth/register-organization', {
          organizationName,
          adminName,
          adminEmail,
          password,
          confirmPassword
        });
        localStorage.setItem('token', data.token);
        login(data.user);
        navigate('/', { state: { newOrganization: data.organization } });
        return;
      }
      if (isRegistering) {
        const password = form.elements.namedItem('password').value;
        const confirmPassword = form.elements.namedItem('confirmPassword').value;
        if (password !== confirmPassword) {
          setError('Passwords do not match.');
          return;
        }
        await api.post('/auth/register', {
          name: form.elements.namedItem('name').value,
          email: form.elements.namedItem('email').value,
          password,
          confirmPassword,
          organizationCode: form.elements.namedItem('organizationCode').value
        });
        navigate('/login', {
          state: { message: 'Your employee account is ready. Sign in with your work email and password.' }
        });
        return;
      }
      const { data } = await api.post('/auth/login', {
        email: form.elements.namedItem('email').value,
        password: form.elements.namedItem('password').value
      });
      localStorage.setItem('token', data.token);
      login(data.user);
      navigate('/');
    } catch (e) {
      setError(e.response?.data?.error || 'Could not connect to WorkDesk. Check that the API is running.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="auth-wrap">
      <section className="auth-art">
        <div className="auth-brand">
          <span className="brand-icon">
            <LifeBuoy size={21} />
          </span>
          workdesk
        </div>
        <div className="art-content">
          <div className="art-kicker">IT SUPPORT, SIMPLIFIED</div>
          <h1>
            Good work starts
            <br />
            with <em>good support.</em>
          </h1>
          <p>One place for your team to get help, track progress, and keep work moving.</p>
          <div className="art-note">
            <div className="tiny-avatars">
              <i>J</i>
              <i>M</i>
              <i>A</i>
            </div>
            <span>Helping teams work better, every day</span>
          </div>
        </div>
        <div className="art-foot">A calmer way to manage IT support.</div>
      </section>

      <section className="auth-form-side">
        <form className="auth-form" onSubmit={submit}>
          {setupResult ? (
            <>
              <div className="form-eyebrow">ORGANIZATION READY</div>
              <h2>{setupResult.name}</h2>
              <p className="muted">
                Share this registration code with your employees so they can join your organization.
              </p>
              <div className="registration-code-result">
                <span>Organization registration code</span>
                <strong>{setupResult.registrationCode}</strong>
                <small>
                  Keep this code private to your organization. You can rotate it later from the admin dashboard.
                </small>
              </div>
              <Link
                className="primary wide auth-continue"
                to="/login"
                onClick={() => setSetupResult(null)}
              >
                Continue to sign in <ArrowUpRight size={17} />
              </Link>
            </>
          ) : (
            <>
              <div className="form-eyebrow">
                {setup ? 'ORGANIZATION SETUP' : isOrgRegistration ? 'CREATE WORKSPACE' : 'WELCOME TO WORKDESK'}
              </div>
              <h2>
                {setup
                  ? 'Initial Administrator Setup'
                  : isOrgRegistration
                    ? 'Create a New Organization'
                    : isRegistering
                      ? 'Create your account'
                      : 'Welcome back'}
              </h2>
              <p className="muted">
                {setup
                  ? 'Create a new organization and its first administrator.'
                  : isOrgRegistration
                    ? 'Set up your organization workspace and become its first Admin.'
                    : isRegistering
                      ? 'Sign up to get support for your team.'
                      : 'Sign in with your work email and password.'}
              </p>
              {error && <div className="error-box">{error}</div>}
              {message && <div className="success-box">{message}</div>}
              {isOrgRegistration && (
                <>
                  <label>
                    Organization name
                    <input
                      name="organizationName"
                      placeholder="e.g. Acme Technologies"
                      required
                      minLength="2"
                      maxLength="160"
                    />
                  </label>
                  <label>
                    Admin full name
                    <input
                      name="adminName"
                      placeholder="e.g. Alex Morgan"
                      required
                      minLength="2"
                      maxLength="100"
                    />
                  </label>
                  <label>
                    Admin email
                    <input
                      name="adminEmail"
                      type="email"
                      autoComplete="email"
                      placeholder="you@company.com"
                      required
                      maxLength="180"
                    />
                  </label>
                </>
              )}
              {(isRegistering || setup) && (
                <label>
                  Full name
                  <input name="name" placeholder="e.g. Alex Morgan" required maxLength="100" />
                </label>
              )}
              {!isOrgRegistration && (
                <label>
                  Work email
                  <input name="email" type="email" autoComplete="email" placeholder="you@company.com" required />
                </label>
              )}
              {setup && (
                <label>
                  Organization name
                  <input name="organizationName" placeholder="e.g. Acme Technologies" required maxLength="160" />
                </label>
              )}
              {isRegistering && (
                <label>
                  Organization registration code
                  <input
                    name="organizationCode"
                    placeholder="e.g. ACM-4M81P9K2"
                    autoCapitalize="characters"
                    required
                  />
                </label>
              )}
              <label>
                {setup ? 'Password' : isAccountCreation ? 'Create password' : 'Password'}
                <input
                  name="password"
                  type="password"
                  autoComplete={isAccountCreation ? 'new-password' : 'current-password'}
                  minLength={isAccountCreation ? 8 : undefined}
                  maxLength={isAccountCreation ? 128 : undefined}
                  pattern={isAccountCreation ? PASSWORD_PATTERN : undefined}
                  title="At least 8 characters, including uppercase and lowercase letters, a number, and a special character."
                  placeholder={isAccountCreation ? 'Create a strong password' : 'Your password'}
                  required
                />
                {isAccountCreation && (
                  <small className="password-rules">
                    At least 8 characters, with uppercase, lowercase, number, and special character.
                  </small>
                )}
              </label>
              {(isRegistering || isOrgRegistration) && (
                <label>
                  Confirm password
                  <input
                    name="confirmPassword"
                    type="password"
                    autoComplete="new-password"
                    minLength="8"
                    maxLength="128"
                    placeholder="Re-enter your password"
                    required
                  />
                </label>
              )}
              {setup && (
                <label>
                  Admin setup key
                  <input
                    name="setupKey"
                    type="password"
                    autoComplete="off"
                    placeholder="Enter the setup key provided by WorkDesk"
                    required
                  />
                </label>
              )}
              {setup && setupAvailable === false && (
                <div className="error-box">
                  Initial administrator setup is not configured. Set a random ADMIN_SETUP_KEY of at least 32
                  characters on the backend.
                </div>
              )}
              {setupCheckFailed && setup && (
                <div className="error-box">
                  Could not reach the setup status endpoint. Check that the latest backend is running.
                </div>
              )}
              <button className="primary wide" disabled={busy || (setup && setupAvailable !== true)}>
                {busy
                  ? isOrgRegistration
                    ? 'Creating organization…'
                    : 'Please wait…'
                  : setup
                    ? 'Set up administrator'
                    : isOrgRegistration
                      ? 'Create organization'
                      : isRegistering
                        ? 'Create employee account'
                        : 'Sign in'}
                <ArrowUpRight size={17} />
              </button>
              {!setup && !isOrgRegistration && !isRegistering && (
                <Link className="secondary-button wide auth-org-cta" to="/register-organization">
                  Create a New Organization <ArrowUpRight size={16} />
                </Link>
              )}
              {!setup && (
                <div className="switch-auth setup-link">
                  {isRegistering || isOrgRegistration ? 'Already have an account?' : 'New to WorkDesk?'}{' '}
                  <Link to={isRegistering || isOrgRegistration ? '/login' : '/register'}>
                    {isRegistering || isOrgRegistration ? 'Sign in' : 'Create an employee account'}
                  </Link>
                </div>
              )}
              {isRegistering && (
                <div className="switch-auth setup-link">
                  Starting a new company? <Link to="/register-organization">Create a New Organization</Link>
                </div>
              )}
              {isOrgRegistration && (
                <div className="switch-auth setup-link">
                  Joining an existing company? <Link to="/register">Create an employee account</Link>
                </div>
              )}
              {!setup && !isRegistering && !isOrgRegistration && (
                <div className="secure-line">
                  <span />
                  Your access level is determined by your WorkDesk account.
                </div>
              )}
            </>
          )}
        </form>
      </section>
    </div>
  );
}

function Dashboard({ user }) {
  const location = useLocation();
  const newOrganization = location.state?.newOrganization || null;
  const [data, setData] = useState(null);
  const [charts, setCharts] = useState(null);
  const [error, setError] = useState('');
  const admin = user.role === 'ADMIN';
  const agent = user.role === 'AGENT';

  useEffect(() => {
    api
      .get('/dashboard')
      .then(r => setData(r.data))
      .catch(e => setError(e.response?.data?.error || 'Unable to load dashboard.'));
    if (admin) {
      api.get('/dashboard/charts').then(r => setCharts(r.data)).catch(() => {});
    }
  }, [admin]);

  const stats = admin
    ? [
        ['Total tickets', data?.total, 'All time'],
        ['Open', data?.open, 'Needs attention'],
        ['In progress', data?.inProgress, 'Being worked on'],
        ['Total people', data?.users, 'In your workspace'],
        ['Employees', data?.employees, 'Employee accounts'],
        ['Agents', data?.agents, 'Support accounts']
      ]
    : agent
      ? [
          ['Assigned to me', data?.total, 'All assignments'],
          ['Pending', data?.open, 'Waiting to start'],
          ['High priority', data?.highPriority, 'Needs attention'],
          ['In progress', data?.inProgress, 'Actively working'],
          ['Resolved', data?.resolved, 'Completed tickets']
        ]
      : [
          ['My tickets', data?.total, 'All requests'],
          ['Open', data?.open, 'Awaiting support'],
          ['In progress', data?.inProgress, 'Being worked on'],
          ['Resolved', data?.resolved, 'Completed']
        ];

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">
            {new Date().toLocaleDateString('en', { weekday: 'long', month: 'long', day: 'numeric' })}
          </div>
          <h1>
            Hello, {user.name} <span className="wave">✳</span>
          </h1>
          <p className="subhead">
            {admin
              ? 'Here’s what’s happening across your help desk.'
              : agent
                ? 'Here’s your support queue at a glance.'
                : 'Here’s the latest on your support requests.'}
          </p>
        </div>
        {user.role === 'EMPLOYEE' && (
          <Link to="/create" className="primary">
            <Plus size={17} />
            New ticket
          </Link>
        )}
      </div>

      {admin && newOrganization && (
        <div className="success-box">
          Welcome to WorkDesk! <strong>{newOrganization.name}</strong> is ready. Share registration code{' '}
          <strong>{newOrganization.registrationCode}</strong> with your employees so they can join.
        </div>
      )}
      {error && <div className="error-box">{error}</div>}

      <section className="stat-grid">
        {stats.map(([label, value, caption], i) => (
          <div className="stat-card" key={label}>
            <div className="stat-top">
              <span>{label}</span>
              <span className={`stat-icon i${i}`}>
                <Activity size={17} />
              </span>
            </div>
            <div className="stat-num">{data ? value : '—'}</div>
            <div className="stat-foot">{caption}</div>
          </div>
        ))}
      </section>

      {admin && <OrganizationPanel />}
      {admin && charts && (
        <Suspense fallback={<div className="loading">Loading charts…</div>}>
          <DashboardCharts charts={charts} />
        </Suspense>
      )}

      <div className="dashboard-grid">
        <section className="panel recent">
          <div className="panel-head">
            <div>
              <h2>Recent tickets</h2>
              <p>Your latest support activity</p>
            </div>
            <Link to="/tickets" className="text-link">
              View all <ArrowUpRight size={15} />
            </Link>
          </div>
          {!data ? (
            <div className="loading">Loading tickets…</div>
          ) : !data.recent.length ? (
            <Empty title="Nothing here yet" text="When you create a ticket, it will show up here." />
          ) : (
            <div className="ticket-table">
              <div className="table-row table-header">
                <span>Ticket</span>
                <span>Priority</span>
                <span>Status</span>
                <span>Updated</span>
              </div>
              {data.recent.map(ticket => (
                <Link className="table-row" to={`/tickets/${ticket.id}`} key={ticket.id}>
                  <span className="ticket-name">
                    <span className="ticket-hash">#{ticket.id}</span>
                    <strong>{ticket.title}</strong>
                  </span>
                  <PriorityTag value={ticket.priority} />
                  <StatusTag value={ticket.status} />
                  <span className="date-text">{new Date(ticket.updatedAt).toLocaleDateString()}</span>
                </Link>
              ))}
            </div>
          )}
        </section>

        <aside className="panel quick-panel">
          <div className="panel-head">
            <div>
              <h2>Quick actions</h2>
              <p>What would you like to do?</p>
            </div>
          </div>
          {user.role === 'EMPLOYEE' && (
            <Link to="/create" className="quick-action">
              <span className="qa-icon blue">
                <Plus />
              </span>
              <span>
                <strong>Create a ticket</strong>
                <small>Tell us what you need help with</small>
              </span>
              <ChevronRight />
            </Link>
          )}
          <Link to="/tickets" className="quick-action">
            <span className="qa-icon green">
              <Ticket />
            </span>
            <span>
              <strong>
                {user.role === 'AGENT'
                  ? 'View assigned tickets'
                  : user.role === 'ADMIN'
                    ? 'View all tickets'
                    : 'Browse tickets'}
              </strong>
              <small>Check on support requests</small>
            </span>
            <ChevronRight />
          </Link>
          <div className="tip">
            <div className="tip-mark">✦</div>
            <div>
              <strong>Need a faster answer?</strong>
              <p>Add details to your ticket so our team can help sooner.</p>
            </div>
          </div>
        </aside>
      </div>
    </>
  );
}

function OrganizationPanel() {
  const [organization, setOrganization] = useState(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [copied, setCopied] = useState(false);

  const load = () =>
    api
      .get('/organization')
      .then(r => {
        setOrganization(r.data);
        setError('');
      })
      .catch(e => setError(e.response?.data?.error || 'Unable to load organization settings.'));

  useEffect(() => {
    load();
  }, []);

  const copyCode = () => {
    if (!organization?.registrationCode || !navigator.clipboard) return;
    navigator.clipboard
      .writeText(organization.registrationCode)
      .then(() => {
        setCopied(true);
        setTimeout(() => setCopied(false), 1800);
      })
      .catch(() => {});
  };

  const regenerate = async () => {
    setBusy(true);
    try {
      const { data } = await api.post('/organization/registration-code/regenerate');
      setOrganization(data);
    } catch (e) {
      setError(e.response?.data?.error || 'Unable to regenerate the registration code.');
    } finally {
      setBusy(false);
    }
  };

  const toggle = async () => {
    if (!organization) return;
    setBusy(true);
    try {
      const { data } = await api.patch('/organization/registration-code', null, {
        params: { active: !organization.registrationCodeActive }
      });
      setOrganization(data);
    } catch (e) {
      setError(e.response?.data?.error || 'Unable to update the registration code.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="panel organization-panel">
      <div className="panel-head">
        <div>
          <div className="eyebrow">ORGANIZATION MANAGEMENT</div>
          <h2>{organization?.name || 'Organization'}</h2>
          <p>{organization ? `Organization ID #${organization.id}` : 'Loading organization details…'}</p>
        </div>
        <Link to="/users" className="text-link">
          View members <ArrowUpRight size={15} />
        </Link>
      </div>
      {error && <div className="error-box">{error}</div>}
      {organization && (
        <>
          <div className="organization-summary">
            <div>
              <span>Employees</span>
              <strong>{organization.employees}</strong>
            </div>
            <div>
              <span>Agents</span>
              <strong>{organization.agents}</strong>
            </div>
            <div>
              <span>Tickets</span>
              <strong>{organization.tickets}</strong>
            </div>
            <div>
              <span>Code status</span>
              <strong className={organization.registrationCodeActive ? 'code-active' : 'code-inactive'}>
                {organization.registrationCodeActive ? 'Active' : 'Inactive'}
              </strong>
            </div>
          </div>
          <div className="organization-code">
            <div>
              <span>Employee registration code</span>
              <strong>{organization.registrationCode}</strong>
              <small>Employees enter this code when joining your organization.</small>
            </div>
            <div className="organization-actions">
              <button className="secondary-button" onClick={copyCode} disabled={busy}>
                {copied ? 'Copied' : 'Copy code'}
              </button>
              <button className="secondary-button" onClick={regenerate} disabled={busy}>
                Regenerate code
              </button>
              <button className="secondary-button" onClick={toggle} disabled={busy}>
                {organization.registrationCodeActive ? 'Deactivate' : 'Activate'} code
              </button>
            </div>
          </div>
        </>
      )}
    </section>
  );
}

function PriorityTag({ value }) {
  return (
    <span className={`priority ${String(value).toLowerCase()}`}>
      <i />
      {nice(value)}
    </span>
  );
}

function StatusTag({ value }) {
  return (
    <span className={`status ${String(value).toLowerCase()}`}>
      <i />
      {nice(value)}
    </span>
  );
}

function Empty({ title, text }) {
  return (
    <div className="empty">
      <div className="empty-icon">
        <Ticket />
      </div>
      <strong>{title}</strong>
      <span>{text}</span>
    </div>
  );
}

function TicketList({ user }) {
  const [page, setPage] = useState(null);
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('');
  const [priority, setPriority] = useState('');
  const [category, setCategory] = useState('');
  const [assignedAgent, setAssignedAgent] = useState('');
  const [agents, setAgents] = useState([]);

  useEffect(() => {
    if (user.role === 'ADMIN') {
      api.get('/users', { params: { role: 'AGENT' } }).then(r => setAgents(r.data)).catch(() => {});
    }
  }, [user.role]);

  useEffect(() => {
    const timer = setTimeout(
      () =>
        api
          .get('/tickets', {
            params: {
              search: search || undefined,
              status: status || undefined,
              priority: priority || undefined,
              category: category || undefined,
              assignedAgent: assignedAgent || undefined,
              page: 0,
              size: 30
            }
          })
          .then(r => setPage(r.data))
          .catch(() => setPage({ content: [] })),
      250
    );
    return () => clearTimeout(timer);
  }, [search, status, priority, category, assignedAgent]);

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">WORKSPACE / SUPPORT</div>
          <h1>Tickets</h1>
          <p className="subhead">Track requests, updates, and resolutions in one place.</p>
        </div>
        {user.role === 'EMPLOYEE' && (
          <Link to="/create" className="primary">
            <Plus size={17} />
            New ticket
          </Link>
        )}
      </div>

      <section className="panel list-panel">
        <div className="filters">
          <div className="search-box">
            <Search size={17} />
            <input
              placeholder="Search title or ticket ID…"
              value={search}
              onChange={e => setSearch(e.target.value)}
            />
          </div>
          <div className="filter-select">
            <Filter size={15} />
            <select value={status} onChange={e => setStatus(e.target.value)}>
              <option value="">All statuses</option>
              {['OPEN', 'IN_PROGRESS', 'ON_HOLD', 'RESOLVED', 'CLOSED'].map(x => (
                <option key={x}>{x}</option>
              ))}
            </select>
          </div>
          <select className="standalone-select" value={priority} onChange={e => setPriority(e.target.value)}>
            <option value="">All priorities</option>
            {['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'].map(x => (
              <option key={x}>{x}</option>
            ))}
          </select>
          <select className="standalone-select" value={category} onChange={e => setCategory(e.target.value)}>
            <option value="">All categories</option>
            {['Hardware', 'Software', 'Network', 'Account access', 'Email', 'Other'].map(x => (
              <option key={x}>{x}</option>
            ))}
          </select>
          {user.role === 'ADMIN' && (
            <select
              className="standalone-select"
              value={assignedAgent}
              onChange={e => setAssignedAgent(e.target.value)}
            >
              <option value="">All agents</option>
              {agents.map(agent => (
                <option key={agent.id} value={agent.id}>
                  {agent.name}
                </option>
              ))}
            </select>
          )}
        </div>

        {!page ? (
          <div className="loading">Loading tickets…</div>
        ) : !page.content?.length ? (
          <Empty title="No matching tickets" text="Try changing your filters or create a new ticket." />
        ) : (
          <div className="ticket-table">
            <div className="table-row table-header">
              <span>Ticket</span>
              <span>Category</span>
              <span>Priority</span>
              <span>Status</span>
            </div>
            {page.content.map(ticket => (
              <Link className="table-row" to={`/tickets/${ticket.id}`} key={ticket.id}>
                <span className="ticket-name">
                  <span className="ticket-hash">#{ticket.id}</span>
                  <strong>
                    {ticket.title}
                    <small>{ticket.description.slice(0, 72)}</small>
                  </strong>
                </span>
                <span className="date-text">{ticket.category}</span>
                <PriorityTag value={ticket.priority} />
                <StatusTag value={ticket.status} />
              </Link>
            ))}
          </div>
        )}
      </section>
    </>
  );
}

function TicketForm() {
  const navigate = useNavigate();
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const submit = async event => {
    event.preventDefault();
    setError('');
    setBusy(true);
    const form = event.currentTarget;
    try {
      const { data } = await api.post('/tickets', {
        title: form.elements.namedItem('title').value,
        description: form.elements.namedItem('description').value,
        category: form.elements.namedItem('category').value,
        priority: form.elements.namedItem('priority').value
      });
      navigate(`/tickets/${data.id}`);
    } catch (e) {
      setError(e.response?.data?.error || 'Could not create ticket.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">WORKSPACE / SUPPORT</div>
          <h1>New ticket</h1>
          <p className="subhead">Tell us what’s happening and we’ll get the right person on it.</p>
        </div>
      </div>
      <form className="panel ticket-form" onSubmit={submit}>
        {error && <div className="error-box">{error}</div>}
        <div className="form-section-title">
          Request details <span>All fields required</span>
        </div>
        <label>
          What do you need help with?
          <input
            name="title"
            placeholder="e.g. Can’t connect to the office printer"
            maxLength="160"
            required
          />
        </label>
        <div className="form-two">
          <label>
            Category
            <select name="category" required defaultValue="">
              <option value="" disabled>
                Select a category
              </option>
              {['Hardware', 'Software', 'Network', 'Account access', 'Email', 'Other'].map(c => (
                <option key={c} value={c}>
                  {c}
                </option>
              ))}
            </select>
          </label>
          <label>
            Priority
            <select name="priority" defaultValue="MEDIUM">
              {['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'].map(c => (
                <option key={c} value={c}>
                  {nice(c)}
                </option>
              ))}
            </select>
          </label>
        </div>
        <label>
          Describe the issue
          <textarea
            name="description"
            placeholder="Include what you were trying to do, what happened, and any error messages…"
            rows="6"
            required
          />
        </label>
        <div className="form-bottom">
          <span>
            <Clock3 size={15} />A support agent will follow up with you.
          </span>
          <button className="primary" disabled={busy}>
            {busy ? 'Submitting…' : 'Submit ticket'}
            <ArrowUpRight size={16} />
          </button>
        </div>
      </form>
    </>
  );
}

function TicketPage({ user }) {
  const { id } = useParams();
  const [detail, setDetail] = useState(null);
  const [agents, setAgents] = useState([]);
  const [error, setError] = useState('');
  const [revision, setRevision] = useState(0);
  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);

  const refresh = () => setRevision(v => v + 1);

  useEffect(() => {
    api
      .get(`/tickets/${id}`)
      .then(r => setDetail(r.data))
      .catch(e =>
        setError(
          e.response?.data?.error ||
            e.response?.data?.message ||
            (e.response?.status
              ? `Unable to load ticket (HTTP ${e.response.status})`
              : 'Unable to load ticket. Check that the API is running.')
        )
      );
  }, [id, revision]);

  useEffect(() => {
    if (user.role === 'ADMIN') {
      api.get('/users', { params: { role: 'AGENT' } }).then(r => setAgents(r.data)).catch(() => {});
    }
  }, [user.role]);

  const comment = async event => {
    event.preventDefault();
    const form = event.currentTarget;
    try {
      await api.post(`/tickets/${id}/comments`, { body: form.elements.namedItem('body').value });
      form.reset();
      refresh();
    } catch (e) {
      setError(e.response?.data?.error || 'Could not post comment.');
    }
  };

  const saveTicket = async event => {
    event.preventDefault();
    setSaving(true);
    setError('');
    const form = event.currentTarget;
    try {
      await api.put(`/tickets/${id}`, {
        title: form.elements.namedItem('title').value,
        description: form.elements.namedItem('description').value,
        category: form.elements.namedItem('category').value,
        priority: form.elements.namedItem('priority').value
      });
      setEditing(false);
      refresh();
    } catch (e) {
      setError(e.response?.data?.error || 'Could not update ticket.');
    } finally {
      setSaving(false);
    }
  };

  const cancelTicket = async () => {
    if (!window.confirm('Cancel this open ticket?')) return;
    setError('');
    try {
      await api.delete(`/tickets/${id}`);
      refresh();
    } catch (e) {
      setError(e.response?.data?.error || 'Could not cancel ticket.');
    }
  };

  const changeStatus = async event => {
    try {
      await api.patch(`/tickets/${id}/status`, null, { params: { status: event.target.value } });
      refresh();
    } catch (e) {
      setError(e.response?.data?.error || 'Could not update status.');
    }
  };

  const assign = async event => {
    try {
      await api.patch(`/tickets/${id}/assignment`, null, {
        params: { agentId: event.target.value || undefined }
      });
      refresh();
    } catch (e) {
      setError(e.response?.data?.error || 'Could not assign ticket.');
    }
  };

  if (error) {
    return (
      <div className="error-box">
        {error} <Link to="/tickets">Back to tickets</Link>
      </div>
    );
  }
  if (!detail) return <div className="loading">Loading ticket…</div>;

  const ticket = detail.ticket;
  const canEdit = user.role === 'EMPLOYEE' && user.id === ticket.creator.id && ticket.status === 'OPEN';

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">
            <Link to="/tickets">TICKETS</Link> / #{ticket.id}
          </div>
          <h1>{ticket.title}</h1>
          <p className="subhead">
            Created by {ticket.creator.name} · {new Date(ticket.createdAt).toLocaleString()}
          </p>
        </div>
        <div className="ticket-actions">
          {canEdit && (
            <>
              <button className="secondary-button" onClick={() => setEditing(!editing)}>
                {editing ? (
                  <>
                    <X size={15} />
                    Stop editing
                  </>
                ) : (
                  <>
                    <Pencil size={15} />
                    Edit ticket
                  </>
                )}
              </button>
              <button className="danger-button" onClick={cancelTicket}>
                <Ban size={15} />
                Cancel ticket
              </button>
            </>
          )}
          {user.role === 'AGENT' && ticket.agent?.id === user.id && (
            <select className="standalone-select" value={ticket.status} onChange={changeStatus}>
              {['OPEN', 'IN_PROGRESS', 'ON_HOLD', 'RESOLVED', 'CLOSED'].map(status => (
                <option key={status} value={status}>
                  {nice(status)}
                </option>
              ))}
            </select>
          )}
        </div>
      </div>

      <div className="detail-grid">
        <section className="panel detail-main">
          <div className="detail-tags">
            <StatusTag value={ticket.status} />
            <PriorityTag value={ticket.priority} />
            <span className="category-pill">{ticket.category}</span>
          </div>

          {editing ? (
            <form className="ticket-form inline-ticket-edit" onSubmit={saveTicket}>
              <label>
                Title
                <input name="title" defaultValue={ticket.title} maxLength="160" required />
              </label>
              <div className="form-two">
                <label>
                  Category
                  <select name="category" defaultValue={ticket.category}>
                    {['Hardware', 'Software', 'Network', 'Account access', 'Email', 'Other'].map(category => (
                      <option key={category} value={category}>
                        {category}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Priority
                  <select name="priority" defaultValue={ticket.priority}>
                    {['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'].map(priority => (
                      <option key={priority} value={priority}>
                        {nice(priority)}
                      </option>
                    ))}
                  </select>
                </label>
              </div>
              <label>
                Description
                <textarea name="description" rows="6" defaultValue={ticket.description} required />
              </label>
              <div className="profile-edit-actions">
                <button type="button" className="secondary-button" onClick={() => setEditing(false)}>
                  Cancel edit
                </button>
                <button className="primary" disabled={saving}>
                  {saving ? 'Saving…' : 'Save ticket'}
                </button>
              </div>
            </form>
          ) : (
            <p className="description">{ticket.description}</p>
          )}

          <div className="detail-divider" />
          <div className="section-heading">
            <h2>Conversation</h2>
            <span>{detail.comments.length} updates</span>
          </div>

          {detail.comments.length === 0 ? (
            <div className="muted conversation-empty">
              No comments yet. Add a note to keep the conversation moving.
            </div>
          ) : (
            <div className="comments">
              {detail.comments.map(item => (
                <div className="comment" key={item.id}>
                  <div className="avatar small">{item.author.name[0]}</div>
                  <div>
                    <div className="comment-meta">
                      <strong>{item.author.name}</strong>
                      <span>
                        {nice(item.author.role)} · {new Date(item.createdAt).toLocaleString()}
                      </span>
                    </div>
                    <p>{item.body}</p>
                  </div>
                </div>
              ))}
            </div>
          )}

          <form className="comment-form" onSubmit={comment}>
            <textarea name="body" placeholder="Write a reply or add more details…" required />
            <button className="primary">
              <Send size={16} />
              Send
            </button>
          </form>
        </section>

        <aside className="panel details-side">
          <h3>Ticket details</h3>
          <Detail label="Ticket ID" value={`#${ticket.id}`} />
          <Detail label="Status" value={<StatusTag value={ticket.status} />} />
          <Detail label="Priority" value={<PriorityTag value={ticket.priority} />} />
          <Detail label="Category" value={ticket.category} />
          <Detail label="Assigned to" value={ticket.agent?.name || 'Not assigned'} />
          {user.role === 'ADMIN' && (
            <select className="assign-select" value={ticket.agent?.id || ''} onChange={assign}>
              <option value="">Unassigned</option>
              {agents
                .filter(a => a.active)
                .map(a => (
                  <option key={a.id} value={a.id}>
                    {a.name}
                  </option>
                ))}
            </select>
          )}
          <Detail label="Last updated" value={new Date(ticket.updatedAt).toLocaleDateString()} />
          <div className="activity-title">Activity</div>
          {detail.history.map(item => (
            <div className="history-item" key={item.id}>
              <span className="history-dot" />
              <div>
                <strong>{item.details}</strong>
                <small>
                  {item.actor.name} · {new Date(item.createdAt).toLocaleString()}
                </small>
              </div>
            </div>
          ))}
        </aside>
      </div>
    </>
  );
}

function Detail({ label, value }) {
  return (
    <div className="detail-row">
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  );
}

function Profile({ user, onUpdate }) {
  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [changingPassword, setChangingPassword] = useState(false);
  const [pwError, setPwError] = useState('');
  const [pwMessage, setPwMessage] = useState('');

  const submit = async event => {
    event.preventDefault();
    setSaving(true);
    setError('');
    setMessage('');
    const form = event.currentTarget;
    try {
      const { data } = await api.put('/profile', {
        name: form.elements.namedItem('name').value,
        email: form.elements.namedItem('email').value,
        currentPassword: form.elements.namedItem('currentPassword').value
      });
      localStorage.setItem('token', data.token);
      onUpdate(data.user);
      setEditing(false);
      setMessage('Your profile settings have been updated.');
    } catch (e) {
      setError(e.response?.data?.error || 'Unable to update profile settings.');
    } finally {
      setSaving(false);
    }
  };

  const submitPassword = async event => {
    event.preventDefault();
    setPwError('');
    setPwMessage('');
    const form = event.currentTarget;
    const currentPassword = form.elements.namedItem('currentPassword').value;
    const newPassword = form.elements.namedItem('newPassword').value;
    const confirmPassword = form.elements.namedItem('confirmPassword').value;
    if (newPassword !== confirmPassword) {
      setPwError('New passwords do not match.');
      return;
    }
    setChangingPassword(true);
    try {
      const { data } = await api.put('/profile/password', {
        currentPassword,
        newPassword,
        confirmPassword
      });
      form.reset();
      setPwMessage(data.message || 'Password updated successfully.');
    } catch (e) {
      setPwError(e.response?.data?.error || 'Unable to change password.');
    } finally {
      setChangingPassword(false);
    }
  };

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">WORKSPACE / ACCOUNT</div>
          <h1>My profile</h1>
          <p className="subhead">Edit your contact details and account settings.</p>
        </div>
        {!editing && (
          <button
            className="primary"
            onClick={() => {
              setError('');
              setMessage('');
              setEditing(true);
            }}
          >
            Edit profile
          </button>
        )}
      </div>

      {error && <div className="error-box">{error}</div>}
      {message && <div className="success-box">{message}</div>}

      <section className="panel profile-panel">
        <div className="profile-hero">
          <div className="avatar profile-large">{user.name?.[0]}</div>
          <div>
            <h2>{user.name}</h2>
            <span>{nice(user.role)}</span>
          </div>
        </div>
        {editing ? (
          <form className="profile-edit-form" onSubmit={submit}>
            <label>
              Full name
              <input name="name" defaultValue={user.name} required maxLength="100" />
            </label>
            <label>
              Email address
              <input name="email" type="email" defaultValue={user.email} required />
            </label>
            <label>
              Current password <small>Required to save account changes</small>
              <input name="currentPassword" type="password" autoComplete="current-password" required />
            </label>
            <div className="profile-edit-actions">
              <button type="button" className="secondary-button" onClick={() => setEditing(false)}>
                Cancel
              </button>
              <button className="primary" disabled={saving}>
                {saving ? 'Saving…' : 'Save changes'}
              </button>
            </div>
            <p className="profile-security-note">Your role is managed by WorkDesk administrators.</p>
          </form>
        ) : (
          <div className="profile-info">
            <Detail label="Full name" value={user.name} />
            <Detail label="Email address" value={user.email} />
            <Detail label="Workspace role" value={nice(user.role)} />
            <Detail label="Account status" value={user.active ? 'Active' : 'Inactive'} />
          </div>
        )}
      </section>

      <section className="panel profile-panel" style={{ marginTop: 18 }}>
        <div className="panel-head">
          <div>
            <h2>Change password</h2>
            <p>Replace a temporary or existing password with a strong personal password.</p>
          </div>
        </div>
        {pwError && <div className="error-box">{pwError}</div>}
        {pwMessage && <div className="success-box">{pwMessage}</div>}
        <form className="profile-edit-form" style={{ paddingTop: 4 }} onSubmit={submitPassword}>
          <label>
            Current password
            <input name="currentPassword" type="password" autoComplete="current-password" required />
          </label>
          <label>
            New password
            <input
              name="newPassword"
              type="password"
              autoComplete="new-password"
              minLength="8"
              pattern={PASSWORD_PATTERN}
              title="At least 8 characters, including uppercase and lowercase letters, a number, and a special character."
              required
            />
            <small className="password-rules">
              At least 8 characters, with uppercase, lowercase, number, and special character.
            </small>
          </label>
          <label>
            Confirm new password
            <input name="confirmPassword" type="password" autoComplete="new-password" minLength="8" required />
          </label>
          <div className="profile-edit-actions">
            <button className="primary" disabled={changingPassword}>
              {changingPassword ? 'Updating…' : 'Update password'}
            </button>
          </div>
        </form>
      </section>
    </>
  );
}

function UsersPage({ user }) {
  const [users, setUsers] = useState([]);
  const [search, setSearch] = useState('');
  const [role, setRole] = useState('');
  const [adding, setAdding] = useState(false);
  const [newRole, setNewRole] = useState('AGENT');
  const [selectedUser, setSelectedUser] = useState(null);
  const [error, setError] = useState('');

  const load = () =>
    api
      .get('/users', { params: { search: search || undefined, role: role || undefined } })
      .then(r => setUsers(r.data))
      .catch(e => setError(e.response?.data?.error || 'Unable to load people.'));

  useEffect(() => {
    load();
  }, [search, role]);

  const submit = async event => {
    event.preventDefault();
    setError('');
    const form = event.currentTarget;
    try {
      await api.post(`/users/${newRole === 'ADMIN' ? 'admins' : 'agents'}`, {
        name: form.elements.namedItem('name').value,
        email: form.elements.namedItem('email').value,
        password: form.elements.namedItem('password').value
      });
      setAdding(false);
      load();
    } catch (e) {
      setError(e.response?.data?.error || `Unable to create ${newRole.toLowerCase()}.`);
    }
  };

  const toggle = async account => {
    setError('');
    try {
      const { data } = await api.patch(`/users/${account.id}/active`, null, {
        params: { active: !account.active }
      });
      if (selectedUser?.id === data.id) setSelectedUser(data);
      load();
    } catch (e) {
      setError(e.response?.data?.error || 'Unable to update account.');
    }
  };

  const openUser = async id => {
    setError('');
    try {
      const { data } = await api.get(`/users/${id}`);
      setSelectedUser(data);
    } catch (e) {
      setError(e.response?.data?.error || 'Unable to load user details.');
    }
  };

  return (
    <>
      <div className="page-heading">
        <div>
          <div className="eyebrow">ADMINISTRATION</div>
          <h1>People</h1>
          <p className="subhead">Manage access to your WorkDesk workspace.</p>
        </div>
        <button className="primary" onClick={() => setAdding(!adding)}>
          <Plus size={16} />
          Add account
        </button>
      </div>

      {error && <div className="error-box">{error}</div>}

      {adding && (
        <form className="panel add-agent" onSubmit={submit}>
          <label>
            Account role
            <select value={newRole} onChange={event => setNewRole(event.target.value)}>
              <option value="AGENT">Agent</option>
              <option value="ADMIN">Admin</option>
            </select>
          </label>
          <label>
            Full name
            <input name="name" required maxLength="100" />
          </label>
          <label>
            Work email
            <input name="email" type="email" required />
          </label>
          <label>
            Temporary password
            <input
              name="password"
              type="password"
              minLength="8"
              pattern={PASSWORD_PATTERN}
              title="Use uppercase, lowercase, a number, a special character, and at least 8 characters."
              required
            />
            <small className="password-rules">
              Uppercase, lowercase, number, special character, and 8+ characters.
            </small>
          </label>
          <button className="primary">Create {newRole === 'ADMIN' ? 'admin' : 'agent'}</button>
        </form>
      )}

      <section className="panel list-panel">
        <div className="filters">
          <div className="search-box">
            <Search size={17} />
            <input
              placeholder="Find a teammate…"
              value={search}
              onChange={e => setSearch(e.target.value)}
            />
          </div>
          <select className="standalone-select" value={role} onChange={e => setRole(e.target.value)}>
            <option value="">All roles</option>
            {['EMPLOYEE', 'AGENT', 'ADMIN'].map(value => (
              <option key={value} value={value}>
                {nice(value)}
              </option>
            ))}
          </select>
          <span className="muted">{users.length} people</span>
        </div>

        <div className="ticket-table">
          <div className="table-row table-header">
            <span>Person</span>
            <span>Role</span>
            <span>Joined</span>
            <span>Access</span>
          </div>
          {users.map(account => (
            <div className="table-row" key={account.id}>
              <button
                type="button"
                className="ticket-name access-button"
                onClick={() => openUser(account.id)}
              >
                <span className="avatar tiny">{account.name[0]}</span>
                <strong>
                  {account.name}
                  <small>{account.email}</small>
                </strong>
              </button>
              <span className="role-pill">{nice(account.role)}</span>
              <span className="date-text">{new Date(account.createdAt).toLocaleDateString()}</span>
              <button
                className={account.active ? 'active-pill access-button' : 'inactive-pill access-button'}
                onClick={() => toggle(account)}
                disabled={account.id === user.id}
                title={account.id === user.id ? 'You cannot deactivate your own account' : ''}
              >
                {account.active ? 'Active' : 'Inactive'}
              </button>
            </div>
          ))}
        </div>
      </section>

      {selectedUser && (
        <div
          className="modal-backdrop"
          role="presentation"
          onMouseDown={event => {
            if (event.target === event.currentTarget) setSelectedUser(null);
          }}
        >
          <section className="confirm-dialog" role="dialog" aria-modal="true" aria-labelledby="user-detail-title">
            <div className="avatar profile-large">{selectedUser.name?.[0]}</div>
            <div className="confirm-copy">
              <span className="confirm-kicker">ORGANIZATION MEMBER</span>
              <h2 id="user-detail-title">{selectedUser.name}</h2>
              <p>{selectedUser.email}</p>
            </div>
            <div style={{ gridColumn: '1 / -1' }}>
              <Detail label="User ID" value={`#${selectedUser.id}`} />
              <Detail label="Role" value={nice(selectedUser.role)} />
              <Detail label="Status" value={selectedUser.active ? 'Active' : 'Inactive'} />
              <Detail label="Joined" value={new Date(selectedUser.createdAt).toLocaleString()} />
            </div>
            <div className="confirm-actions">
              {selectedUser.id !== user.id && (
                <button className="secondary-button" onClick={() => toggle(selectedUser)}>
                  {selectedUser.active ? 'Deactivate account' : 'Activate account'}
                </button>
              )}
              <button className="primary" onClick={() => setSelectedUser(null)}>
                Close
              </button>
            </div>
          </section>
        </div>
      )}
    </>
  );
}

function NotFound() {
  return (
    <div className="empty">
      <strong>Page not found</strong>
      <Link to="/">Return to overview</Link>
    </div>
  );
}
