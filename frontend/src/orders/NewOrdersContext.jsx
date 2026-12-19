import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import { useToast } from '../components/Toast';

const POLL_INTERVAL_MS = 15000;

const NewOrdersContext = createContext(null);

// Ids restart when the in-memory database resets, so id + timestamp identifies an order reliably
const orderKey = (order) => `${order.id}@${order.createdAt}`;
const latestTime = (orders) => orders.reduce((max, order) => Math.max(max, Date.parse(order.createdAt)), 0);

function loadSeenState(storageKey) {
  if (!storageKey) return null;
  try {
    return JSON.parse(localStorage.getItem(storageKey));
  } catch {
    return null;
  }
}

/**
 * For admins: polls the order list and tracks which orders they have not looked at yet.
 * An order counts as "new" when it was placed after the admin's last "Mark all as seen"
 * (or their first visit) and they have not opened it. The seen state is kept per admin in localStorage.
 */
export function NewOrdersProvider({ children }) {
  const { user, isAdmin } = useAuth();
  const showToast = useToast();
  const storageKey = isAdmin ? `stockflow.seenOrders.${user.id}` : null;

  const [orders, setOrders] = useState(null);
  // { since: epoch ms, seen: [orderKey] }, or null until we know the admin's starting point
  const [seenState, setSeenState] = useState(() => loadSeenState(storageKey));
  const [trackedKey, setTrackedKey] = useState(storageKey);
  const knownKeysRef = useRef(null);

  // A different admin (or a logout) starts from that user's own saved state
  if (trackedKey !== storageKey) {
    setTrackedKey(storageKey);
    setSeenState(loadSeenState(storageKey));
    setOrders(null);
  }

  const refresh = useCallback(async () => {
    const latest = await api.getOrders();
    setOrders(latest);
    return latest;
  }, []);

  useEffect(() => {
    if (!storageKey) return undefined;
    knownKeysRef.current = null;
    const poll = () => {
      if (!document.hidden) refresh().catch(() => {}); // keep showing the last known list
    };
    poll();
    const timer = setInterval(poll, POLL_INTERVAL_MS);
    document.addEventListener('visibilitychange', poll);
    return () => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', poll);
    };
  }, [storageKey, refresh]);

  const isNew = useCallback(
    (order) => Boolean(
      seenState
      && order.customerEmail !== user?.email // an admin's own orders are never "new" to them
      && Date.parse(order.createdAt) > seenState.since
      && !seenState.seen.includes(orderKey(order)),
    ),
    [seenState, user],
  );

  // Set the starting point on the first visit, drop seen keys for orders that no longer exist,
  // and announce orders that arrived since the previous poll
  useEffect(() => {
    if (!orders) return;
    const keys = new Set(orders.map(orderKey));
    setSeenState((current) => {
      if (!current) return { since: latestTime(orders), seen: [] };
      const seen = current.seen.filter((key) => keys.has(key));
      return seen.length === current.seen.length ? current : { ...current, seen };
    });

    if (knownKeysRef.current) {
      const arrived = orders.filter((order) => !knownKeysRef.current.has(orderKey(order)) && order.customerEmail !== user?.email);
      if (arrived.length === 1) {
        showToast(`New order #${arrived[0].id} from ${arrived[0].customerName}`);
      } else if (arrived.length > 1) {
        showToast(`${arrived.length} new orders received`);
      }
    }
    knownKeysRef.current = keys;
  }, [orders, showToast, user]);

  useEffect(() => {
    if (storageKey && seenState) {
      localStorage.setItem(storageKey, JSON.stringify(seenState));
    }
  }, [storageKey, seenState]);

  const newCount = orders && storageKey ? orders.filter(isNew).length : 0;

  useEffect(() => {
    document.title = newCount > 0 ? `(${newCount}) StockFlow` : 'StockFlow';
  }, [newCount]);

  const value = useMemo(() => ({
    orders: storageKey ? orders : null,
    newCount,
    latestOrderKey: orders?.[0] ? orderKey(orders[0]) : null,
    isNew: storageKey ? isNew : () => false,
    refresh,
    markSeen: (order) => {
      if (isNew(order)) {
        setSeenState((current) => ({ ...current, seen: [...current.seen, orderKey(order)] }));
      }
    },
    markAllSeen: () => {
      setSeenState((current) => ({ since: Math.max(current?.since ?? 0, latestTime(orders ?? [])), seen: [] }));
    },
  }), [storageKey, orders, newCount, isNew, refresh]);

  return <NewOrdersContext.Provider value={value}>{children}</NewOrdersContext.Provider>;
}

export function useNewOrders() {
  return useContext(NewOrdersContext);
}
