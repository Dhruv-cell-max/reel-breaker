// Pure, deterministic analysis of aggregated daily counts. No storage, no logging.
//
// Principles:
//  - Say only what the numbers support; with too little data, say so.
//  - Suggestions only ever lower the limit, gradually (never more than a quarter at once).
//  - Repeated requests to raise the limit lengthen the in-app pause; they are never punished.

export const SCHEMA_VERSION = 1;
const MIN_DAYS_FOR_SUGGESTION = 5;

export class ValidationError extends Error {}

const int = (value, min, max) =>
  Number.isFinite(value) ? Math.min(max, Math.max(min, Math.trunc(value))) : min;

export function validate(payload) {
  if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
    throw new ValidationError('Body must be a JSON object');
  }
  if (payload.schemaVersion !== SCHEMA_VERSION) {
    throw new ValidationError('Unsupported schemaVersion');
  }
  if (!Array.isArray(payload.days) || payload.days.length > 31) {
    throw new ValidationError('days must be an array of at most 31 entries');
  }
  if (!Number.isFinite(payload.currentAllowanceMinutes)) {
    throw new ValidationError('currentAllowanceMinutes is required');
  }
  return {
    currentAllowanceMinutes: int(payload.currentAllowanceMinutes, 1, 1440),
    days: payload.days.map((d) => ({
      daysAgo: int(d?.daysAgo, 0, 60),
      weekday: int(d?.weekday, 1, 7),
      used: int(d?.usedMinutes, 0, 1440),
      allowance: int(d?.allowanceMinutes, 0, 1440),
      limitReached: d?.limitReached === true,
      longestSession: int(d?.longestSessionMinutes, 0, 1440),
      increaseRequests: int(d?.increaseRequests, 0, 100),
      increasesGranted: int(d?.increasesGranted, 0, 100),
      reductions: int(d?.reductions, 0, 100),
    })),
  };
}

const sum = (list, pick) => list.reduce((total, item) => total + pick(item), 0);
const average = (list, pick) => (list.length ? sum(list, pick) / list.length : 0);
const roundUpTo5 = (n) => Math.ceil(n / 5) * 5;
const plural = (n, word) => `${n} ${word}${n === 1 ? '' : 's'}`;

export function analyze(payload) {
  const { days, currentAllowanceMinutes: current } = validate(payload);
  const completed = days.filter((d) => d.daysAgo >= 1);
  const week = completed.filter((d) => d.daysAgo <= 7);
  const previousWeek = completed.filter((d) => d.daysAgo >= 8 && d.daysAgo <= 14);
  const lastSevenIncludingToday = days.filter((d) => d.daysAgo <= 6);
  const requests = sum(lastSevenIncludingToday, (d) => d.increaseRequests);
  const granted = sum(lastSevenIncludingToday, (d) => d.increasesGranted);
  const reductions = sum(days, (d) => d.reductions);

  const observations = [];
  const note = (title, detail) => observations.push({ title, detail });

  if (completed.length < 3) {
    note(
      'Still learning your rhythm',
      `Patterns become meaningful after a few days. ${plural(completed.length, 'completed day')} recorded so far.`,
    );
  } else if (week.length > 0) {
    const within = week.filter((d) => !d.limitReached).length;
    note(
      within === week.length ? 'Every tracked day within your limit' : 'Keeping to your limit',
      `You stayed under your limit on ${within} of the last ${plural(week.length, 'tracked day')}.`,
    );
  }

  if (week.length >= 3 && previousWeek.length >= 3) {
    const now = average(week, (d) => d.used);
    const before = average(previousWeek, (d) => d.used);
    if (before > 0) {
      const change = Math.round(((now - before) / before) * 100);
      if (change <= -10) {
        note('Less time than the week before', `Your daily average fell ${-change}%, to about ${Math.round(now)} min.`);
      } else if (change >= 10) {
        note('More time than the week before', `Your daily average rose ${change}%, to about ${Math.round(now)} min.`);
      } else {
        note('A steady week', `Your daily average held at about ${Math.round(now)} min.`);
      }
    }
  }

  const longSessions = week.filter((d) => d.used >= 10 && d.longestSession >= d.used * 0.7).length;
  if (longSessions >= 3) {
    note(
      'Mostly one long stretch',
      `On ${longSessions} days most of your Reels time was a single sitting. Deciding when to stop before you start can help.`,
    );
  }

  const weekend = completed.filter((d) => d.weekday >= 6);
  const weekdays = completed.filter((d) => d.weekday <= 5);
  if (weekend.length >= 2 && weekdays.length >= 4) {
    const weekendAvg = average(weekend, (d) => d.used);
    const weekdayAvg = average(weekdays, (d) => d.used);
    if (weekendAvg >= weekdayAvg * 1.3 && weekendAvg - weekdayAvg >= 5) {
      note(
        'Weekends run higher',
        `About ${Math.round(weekendAvg)} min on weekends versus ${Math.round(weekdayAvg)} min on weekdays.`,
      );
    }
  }

  if (requests >= 3) {
    note(
      'Several requests to raise your limit',
      `${plural(requests, 'request')} this week. Your checkpoint pause is a little longer for now, so each choice stays deliberate.`,
    );
  }
  if (requests > granted && requests > 0) {
    note('You stepped back', `${plural(requests - granted, 'time')} this week you started to raise your limit and decided not to.`);
  }
  if (reductions > 0) {
    note('You tightened your limit', `${plural(reductions, 'reduction')} in the last four weeks. That was your choice.`);
  }

  let suggestion = null;
  if (week.length >= MIN_DAYS_FOR_SUGGESTION) {
    const within = week.filter((d) => !d.limitReached).length / week.length;
    const avg = average(week, (d) => d.used);
    const reached = week.filter((d) => d.limitReached).length;
    if (within >= 0.7 && requests < 3 && avg <= current * 0.75 && current > 5) {
      const gradualFloor = roundUpTo5(current * 0.75);
      const minutes = Math.max(5, gradualFloor, roundUpTo5(avg * 1.15));
      if (minutes < current) {
        suggestion = {
          minutes,
          rationale: `You have averaged about ${Math.round(avg)} min a day, comfortably under ${current} min. A limit of ${minutes} min would still leave room.`,
        };
      }
    } else if (reached >= 4) {
      note(
        'The limit is doing its job',
        'You reached it on most days. Keeping it steady for another week is progress; there is no need to change it now.',
      );
    }
  }

  const checkpointExtraPauseSeconds = requests >= 5 || granted >= 3 ? 60 : requests >= 3 ? 30 : 0;

  return {
    schemaVersion: SCHEMA_VERSION,
    observations: observations.slice(0, 6),
    suggestion,
    checkpointExtraPauseSeconds,
  };
}
