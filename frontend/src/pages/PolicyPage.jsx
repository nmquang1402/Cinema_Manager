import Header from '../components/Header.jsx'
import SiteFooter from '../components/SiteFooter.jsx'

export default function PolicyPage({ page, user, onLogout }) {
  return (
    <>
      <Header user={user} onLogout={onLogout} />
      <main className="policy-page">
        <a className="back-home" href="/">← Về trang chủ</a>
        <h1>{page.title}</h1>
        <p className="policy-updated">Cập nhật lần cuối: {page.updated}</p>
        {page.intro && <p className="policy-intro">{page.intro}</p>}
        {page.sections.map((section) => (
          <section className="policy-section" key={section.heading}>
            <h2>{section.heading}</h2>
            {(section.paragraphs || []).map((paragraph) => (
              <p key={paragraph}>{paragraph}</p>
            ))}
            {section.bullets && (
              <ul>
                {section.bullets.map((item) => <li key={item}>{item}</li>)}
              </ul>
            )}
          </section>
        ))}
      </main>
      <SiteFooter />
    </>
  )
}
