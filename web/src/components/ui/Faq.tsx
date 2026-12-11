export function Faq({ title, items }: { title: string; items: { q: string; a: string }[] }) {
  return (
    <section id="faq" className="mx-auto w-full max-w-6xl">
      <h2 className="mb-12 text-center text-3xl font-semibold sm:text-4xl">{title}</h2>
      <div className="flex flex-col">
        {items.map((item, i) => (
          <details key={item.q} className="group border-b border-border first:border-t">
            <summary className="-mx-4 flex cursor-pointer list-none items-center gap-5 rounded-lg px-4 py-7 transition-colors hover:bg-surface-raised [&::-webkit-details-marker]:hidden">
              <span aria-hidden className="num flex h-9 w-9 shrink-0 items-center justify-center rounded-md border border-border text-sm text-muted transition-colors group-hover:border-border-strong group-hover:text-text">{i + 1}</span>
              <span className="flex-1 text-lg font-medium sm:text-xl">{item.q}</span>
              <span aria-hidden className="text-3xl font-light leading-none text-muted transition-transform group-hover:text-text group-open:rotate-45">+</span>
            </summary>
            <p className="pb-7 pl-14 text-[17px] leading-relaxed text-muted sm:text-lg">{item.a}</p>
          </details>
        ))}
      </div>
    </section>
  );
}
