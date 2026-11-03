import { ChangeDetectionStrategy, Component, OnDestroy, effect, input, output, signal } from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';

import { Icon } from '../shared/icon';

/** The parts of the Web Speech API used here, including the on-device options only recent Chrome has. */
interface Recognition {
  lang: string;
  interimResults: boolean;
  continuous: boolean;
  processLocally?: boolean;
  onresult: ((event: { resultIndex: number; results: ArrayLike<{ isFinal: boolean; 0: { transcript: string } }> }) => void) | null;
  onerror: ((event: { error: string }) => void) | null;
  onend: (() => void) | null;
  start(): void;
  stop(): void;
  abort(): void;
}

interface RecognitionClass {
  new (): Recognition;
  available?: (options: { langs: string[]; processLocally: boolean }) => Promise<string>;
}

type State = 'idle' | 'listening' | 'nothing' | 'permission' | 'failed';

/** Recognition locale for the app language; Tunisian asks for `ar-TN`. */
export function dictationLocale(lang: string): string {
  return lang === 'ar-TN' ? 'ar-TN' : lang === 'fr' ? 'fr-FR' : 'en-US';
}

/**
 * Only Google Chrome is asked: plain Chromium builds expose the same `available()` but crash the page when it is
 * called (no on-device speech service), and other browsers based on it may do the same.
 */
function isGoogleChrome(): boolean {
  const brands = (navigator as unknown as { userAgentData?: { brands?: { brand: string }[] } }).userAgentData?.brands;
  return !!brands?.some((b) => b.brand === 'Google Chrome');
}

function recognitionClass(): RecognitionClass | undefined {
  const w = globalThis as unknown as { SpeechRecognition?: RecognitionClass; webkitSpeechRecognition?: RecognitionClass };
  return w.SpeechRecognition ?? w.webkitSpeechRecognition;
}

/**
 * Dictation of the description, shown only where the browser promises on-device recognition
 * (`processLocally`, recent Google Chrome) with the language model already installed. Elsewhere the browser would send
 * the audio to its vendor's servers, so there is no button.
 */
@Component({
  selector: 'app-dictation',
  imports: [TranslocoPipe, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (available()) {
      <div class="dictation">
        <button type="button" class="btn btn-small" (click)="toggle()" [attr.aria-pressed]="state() === 'listening'">
          <app-icon [name]="state() === 'listening' ? 'close' : 'mic'" />
          {{ (state() === 'listening' ? 'dictation.stop' : 'dictation.start') | transloco }}
        </button>
        <span class="small muted" aria-live="polite">
          @switch (state()) {
            @case ('listening') { {{ partial() || ('dictation.listening' | transloco) }} }
            @case ('idle') { {{ 'dictation.hint' | transloco }} }
            @default { {{ 'dictation.' + state() | transloco }} }
          }
        </span>
      </div>
    }
  `,
  styles: `
    .dictation {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 6px 12px;
      margin-block-start: 8px;
    }
    .dictation .btn {
      gap: 6px;
    }
  `,
})
export class Dictation implements OnDestroy {
  readonly lang = input.required<string>();
  readonly heard = output<string>();

  protected readonly available = signal(false);
  protected readonly state = signal<State>('idle');
  protected readonly partial = signal('');
  private recognition: Recognition | null = null;

  constructor() {
    effect(() => {
      const locale = dictationLocale(this.lang());
      this.recognition?.abort();
      this.available.set(false);
      const Recognition = recognitionClass();
      if (!Recognition?.available || !isGoogleChrome()) return;
      Recognition.available({ langs: [locale], processLocally: true })
        .then((status) => this.available.set(status === 'available'))
        .catch(() => this.available.set(false));
    });
  }

  protected toggle(): void {
    if (this.state() === 'listening') {
      this.recognition?.stop();
      return;
    }
    const Recognition = recognitionClass();
    if (!Recognition) return;
    const recognition = new Recognition();
    recognition.lang = dictationLocale(this.lang());
    recognition.processLocally = true;
    recognition.interimResults = true;
    recognition.continuous = false;
    let final = '';
    recognition.onresult = (event) => {
      let interim = '';
      for (let i = event.resultIndex; i < event.results.length; i++) {
        const result = event.results[i];
        if (result.isFinal) final += result[0].transcript;
        else interim += result[0].transcript;
      }
      this.partial.set((final + interim).trim());
    };
    recognition.onerror = (event) => {
      this.state.set(
        event.error === 'not-allowed' || event.error === 'service-not-allowed'
          ? 'permission'
          : event.error === 'no-speech'
            ? 'nothing'
            : event.error === 'aborted'
              ? 'idle'
              : 'failed',
      );
    };
    recognition.onend = () => {
      const text = final.trim();
      if (text) this.heard.emit(text);
      if (this.state() === 'listening') this.state.set(text ? 'idle' : 'nothing');
      this.partial.set('');
      this.recognition = null;
    };
    this.recognition = recognition;
    this.partial.set('');
    this.state.set('listening');
    recognition.start();
  }

  ngOnDestroy(): void {
    this.recognition?.abort();
  }
}
