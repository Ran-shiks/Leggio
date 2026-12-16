const DEFAULT_WPM = 230;
const CHARS_PER_WORD = 6;
const MIN_PAGES = 5;

/** Reading speed measured on the pages turned by the reader; a default is used until 5 pages are known. */
export class ReadingSpeed {
  private pages = 0;
  private chars = 0;
  private ms = 0;

  record(chars: number, ms: number): void {
    this.pages += 1;
    this.chars += chars;
    this.ms += ms;
  }

  wordsPerMinute(): number {
    if (this.pages < MIN_PAGES || this.ms <= 0) return DEFAULT_WPM;
    const measured = this.chars / CHARS_PER_WORD / (this.ms / 60000);
    return Math.min(Math.max(measured, 100), 600);
  }

  /** Whole minutes (never 0) to read `chars` more characters. */
  minutesFor(chars: number): number {
    return Math.max(1, Math.round(chars / CHARS_PER_WORD / this.wordsPerMinute()));
  }
}
