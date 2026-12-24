const SHORT_MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

export interface MonthOption {
  label: string;
  value: string; // YYYY-MM (local timezone)
}

/** Returns local YYYY-MM without UTC drift (safe around midnight in IST and other timezones). */
export function getCurrentYearMonth(now: Date = new Date()): string {
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  return `${year}-${month}`;
}

/** Returns local YYYY-MM-DD without UTC drift. */
export function getCurrentDateString(now: Date = new Date()): string {
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

/** Returns the most recent `count` months in local time, newest first. */
export function getRecentMonths(count: number = 6, now: Date = new Date()): MonthOption[] {
  const options: MonthOption[] = [];
  for (let i = 0; i < count; i++) {
    // Use day 1 to avoid overflow bugs (e.g., March 31 minus 1 month skipping Feb)
    const d = new Date(now.getFullYear(), now.getMonth() - i, 1);
    const year = d.getFullYear();
    const monthIndex = d.getMonth();
    options.push({
      label: `${SHORT_MONTHS[monthIndex]} ${year}`,
      value: `${year}-${String(monthIndex + 1).padStart(2, '0')}`,
    });
  }
  return options;
}

/** Returns selectable years dynamically up to the current local year (no hardcoded year list). */
export function getSelectableYears(pastYears: number = 4, now: Date = new Date()): number[] {
  const currentYear = now.getFullYear();
  const years: number[] = [];
  for (let y = currentYear - pastYears; y <= currentYear; y++) {
    years.push(y);
  }
  return years;
}

/** Formats a YYYY-MM string into "Dec 2026". */
export function formatMonthLabel(yearMonth: string): string {
  const parts = yearMonth.split('-');
  if (parts.length !== 2) return yearMonth;
  const year = Number(parts[0]);
  const monthIdx = Number(parts[1]) - 1;
  if (!Number.isFinite(year) || monthIdx < 0 || monthIdx > 11) return yearMonth;
  return `${SHORT_MONTHS[monthIdx]} ${year}`;
}

/** Formats a live local date + time clock string, e.g. "Thu, 24 Dec 2026 • 1:11:17 PM". */
export function formatLiveDateTime(now: Date): string {
  const datePart = now.toLocaleDateString(undefined, {
    weekday: 'short',
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  });
  const timePart = now.toLocaleTimeString(undefined, {
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: true,
  });
  return `${datePart} • ${timePart}`;
}
