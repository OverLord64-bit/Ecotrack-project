import { useEffect, useRef } from 'react';

/** Subscribes to one space's Server-Sent Events stream. The browser reconnects by itself. */
export function useEventStream<E>(url: string, onEvent: (event: E) => void) {
  const handler = useRef(onEvent);
  handler.current = onEvent;

  useEffect(() => {
    const source = new EventSource(url, { withCredentials: true });
    source.addEventListener('report', (e) => handler.current(JSON.parse((e as MessageEvent).data) as E));
    return () => source.close();
  }, [url]);
}
