import { LogoMark } from './Icons';

/** Two-column layout shared by the login and register pages. */
export default function AuthLayout({ title, subtitle, children }) {
  return (
    <div className="auth-page">
      <section className="auth-brand">
        <div className="brand">
          <LogoMark />
          <span>StockFlow</span>
        </div>
        <div>
          <h2>Move stock. <em>Move fast.</em></h2>
          <ul className="auth-points">
            <li>Live stock levels with low-stock alerts</li>
            <li>Orders tracked from placement to delivery</li>
            <li>Role-based access for admins and customers</li>
          </ul>
        </div>
        <p className="auth-foot">Spring Boot · React · JWT</p>
      </section>

      <section className="auth-form-wrap">
        <div className="auth-form">
          <h1>{title}</h1>
          <p className="muted">{subtitle}</p>
          {children}
        </div>
      </section>
    </div>
  );
}
