export function ErrorBanner({ message }: { message: string | undefined }) {
  if (!message) {
    return null;
  }
  return (
    <div className="banner banner-error" role="alert">
      {message}
    </div>
  );
}

export function Loading({ what }: { what: string }) {
  return <p className="muted">Loading {what}…</p>;
}

export function Badge({ value }: { value: string }) {
  return <span className={`badge badge-${value.toLowerCase()}`}>{value.replace('_', ' ')}</span>;
}
