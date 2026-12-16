import { DEFAULT_SETTINGS, type Host, type ReaderSettings } from '../host/Host';
import type { BookReader } from '../reader/BookReader';
import { applyTheme } from './styles';

/** Holds the settings of this device: applies them to the reader and saves every change through the host. */
export class SettingsController {
  private current: ReaderSettings = { ...DEFAULT_SETTINGS };
  private listeners: Array<(s: ReaderSettings) => void> = [];

  constructor(
    private readonly host: Host,
    private readonly reader: BookReader,
    private readonly view: HTMLElement,
  ) {}

  /** Reads the saved settings and gives them to the reader before the book opens. */
  async load(): Promise<void> {
    this.current = { ...DEFAULT_SETTINGS, ...(await this.host.getSettings()) };
    applyTheme(this.view, this.current);
    await this.reader.applySettings(this.current);
  }

  get(): ReaderSettings {
    return this.current;
  }

  onChange(listener: (s: ReaderSettings) => void): void {
    this.listeners.push(listener);
  }

  async apply(partial: Partial<ReaderSettings>): Promise<void> {
    this.current = { ...this.current, ...partial };
    applyTheme(this.view, this.current);
    this.listeners.forEach((l) => l(this.current));
    await this.host.saveSettings(this.current);
    await this.reader.applySettings(this.current);
  }
}
