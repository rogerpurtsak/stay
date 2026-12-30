import { createSwipeSubmitter } from './swipeSubmitter';

function deferred<T = void>() {
  let resolve!: (v: T) => void;
  let reject!: (e: unknown) => void;
  const promise = new Promise<T>((res, rej) => { resolve = res; reject = rej; });
  return { promise, resolve, reject };
}

describe('createSwipeSubmitter', () => {
  it('confirms a saved vote', async () => {
    const onConfirmed = jest.fn();
    const s = createSwipeSubmitter({ post: jest.fn().mockResolvedValue(undefined), onConfirmed, onFailed: jest.fn() });
    await expect(s.submit('a', true)).resolves.toBe(true);
    expect(onConfirmed).toHaveBeenCalledWith('a', true);
    expect(s.isSaving()).toBe(false);
  });

  it('does not advance when the vote failed, and allows a retry', async () => {
    const onConfirmed = jest.fn();
    const onFailed = jest.fn();
    const post = jest.fn().mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(undefined);
    const s = createSwipeSubmitter({ post, onConfirmed, onFailed });

    await expect(s.submit('a', true)).resolves.toBe(false);
    expect(onConfirmed).not.toHaveBeenCalled();
    expect(onFailed).toHaveBeenCalledTimes(1);
    expect(s.isSaving()).toBe(false);

    await expect(s.submit('a', true)).resolves.toBe(true);       // retry works
    expect(onConfirmed).toHaveBeenCalledTimes(1);
  });

  it('blocks overlapping submissions while one is saving', async () => {
    const d = deferred();
    const post = jest.fn().mockReturnValue(d.promise);
    const s = createSwipeSubmitter({ post, onConfirmed: jest.fn(), onFailed: jest.fn() });

    const first = s.submit('a', true);
    expect(s.isSaving()).toBe(true);
    await expect(s.submit('b', false)).resolves.toBe(false);
    expect(post).toHaveBeenCalledTimes(1);

    d.resolve();
    await expect(first).resolves.toBe(true);
    expect(s.isSaving()).toBe(false);
  });

  it('never sends the same card twice', async () => {
    const post = jest.fn().mockResolvedValue(undefined);
    const s = createSwipeSubmitter({ post, onConfirmed: jest.fn(), onFailed: jest.fn() });
    await s.submit('a', true);
    await expect(s.submit('a', true)).resolves.toBe(false);
    expect(post).toHaveBeenCalledTimes(1);
  });
});
