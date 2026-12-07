import { utcDate } from './today';

describe('utcDate', () => {
  it('writes a date as the API does', () => {
    expect(utcDate(new Date('2026-12-07T10:00:00Z'))).toBe('2026-12-07');
  });

  // Half an hour either side of midnight in UTC. East of UTC the browser is already in the next day
  // at the first instant, west of it still in the day before at the second: a date taken from the
  // browser's own clock gets one of the two wrong on any machine that is not set to UTC itself
  it('counts the day in UTC, whatever day the browser is in', () => {
    expect(utcDate(new Date('2026-12-07T23:30:00Z'))).toBe('2026-12-07');
    expect(utcDate(new Date('2026-12-08T00:30:00Z'))).toBe('2026-12-08');
  });
});
