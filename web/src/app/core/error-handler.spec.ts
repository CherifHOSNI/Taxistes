import { AppErrorHandler } from './error-handler';

describe('AppErrorHandler', () => {
  it('ignores cancellations and reports everything else', () => {
    const handler = new AppErrorHandler();
    const log = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    handler.handleError(new DOMException('The workers were terminated', 'AbortError'));
    handler.handleError({ rejection: new DOMException('aborted', 'AbortError') });
    expect(log).not.toHaveBeenCalled();
    handler.handleError(new Error('boom'));
    expect(log).toHaveBeenCalled();
    log.mockRestore();
  });
});
