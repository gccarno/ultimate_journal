import type { Quote } from "../types";

export const credit = (q: Pick<Quote, "author" | "source">) => [q.author, q.source].filter(Boolean).join(", ");

export function DayQuote({ quote }: { quote: Quote }) {
  const by = credit(quote);
  return (
    <figure className="day-quote" aria-label="Quote">
      <blockquote>{quote.text}</blockquote>
      {by && <figcaption>{by}</figcaption>}
    </figure>
  );
}
