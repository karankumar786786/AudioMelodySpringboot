import { afterEach, describe, expect, test } from "bun:test";
import * as fs from "node:fs";
import * as os from "node:os";
import * as path from "node:path";
import { PassThrough, Readable } from "node:stream";
import { NonRetriableError } from "inngest";
import { downloadObject, putObjectWithTimeout } from "../lib/s3";

const tempFiles: string[] = [];

function tmpPath(name: string): string {
  const filePath = path.join(
    os.tmpdir(),
    `s3-dl-test-${Date.now()}-${Math.random().toString(16).slice(2)}-${name}`,
  );
  tempFiles.push(filePath);
  return filePath;
}

afterEach(() => {
  for (const filePath of tempFiles.splice(0)) {
    if (fs.existsSync(filePath)) fs.unlinkSync(filePath);
  }
});

describe("downloadObject", () => {
  test("downloads full stream content when healthy", async () => {
    const dest = tmpPath("ok.bin");
    const payload = Buffer.from("hello-s3-stream-world");
    const client = {
      send: async () => ({
        Body: Readable.from([payload.subarray(0, 6), payload.subarray(6)]),
        ContentLength: payload.length,
      }),
    } as any;

    await downloadObject("test-bucket", "ok.bin", dest, {
      client,
      idleTimeoutMs: 500,
      maxAttempts: 2,
      retryDelayMs: 10,
    });

    expect(fs.readFileSync(dest)).toEqual(payload);
  });

  test("aborts stalled mid-stream download, removes partial file, and retries to success", async () => {
    const dest = tmpPath("stall-retry.bin");
    let calls = 0;
    let firstAborted = false;
    const payload = Buffer.from("complete-audio-payload");

    const client = {
      send: async (_cmd: any, opts?: { abortSignal?: AbortSignal }) => {
        calls++;
        if (calls === 1) {
          const stalled = new PassThrough();
          stalled.write(Buffer.from("partial"));
          opts?.abortSignal?.addEventListener("abort", () => {
            firstAborted = true;
            stalled.destroy(new Error("aborted"));
          });
          return { Body: stalled, ContentLength: payload.length };
        }
        return {
          Body: Readable.from([payload]),
          ContentLength: payload.length,
        };
      },
    } as any;

    await downloadObject("test-bucket", "stall.bin", dest, {
      client,
      idleTimeoutMs: 80,
      maxAttempts: 2,
      retryDelayMs: 10,
    });

    expect(calls).toBe(2);
    expect(firstAborted).toBe(true);
    expect(fs.readFileSync(dest)).toEqual(payload);
  });

  test("fails after maxAttempts when stream stays stalled and leaves no partial file", async () => {
    const dest = tmpPath("stall-fail.bin");
    let calls = 0;
    const client = {
      send: async (_cmd: any, opts?: { abortSignal?: AbortSignal }) => {
        calls++;
        const stalled = new PassThrough();
        stalled.write(Buffer.from("part"));
        opts?.abortSignal?.addEventListener("abort", () => {
          stalled.destroy(new Error("aborted"));
        });
        return { Body: stalled, ContentLength: 100 };
      },
    } as any;

    await expect(
      downloadObject("test-bucket", "forever.bin", dest, {
        client,
        idleTimeoutMs: 60,
        maxAttempts: 2,
        retryDelayMs: 10,
      }),
    ).rejects.toThrow();

    expect(calls).toBe(2);
    expect(fs.existsSync(dest)).toBe(false);
  });

  test("fails fast with NonRetriableError on NoSuchKey errors", async () => {
    const dest = tmpPath("missing.bin");
    let calls = 0;
    const client = {
      send: async () => {
        calls++;
        const err: any = new Error("The specified key does not exist.");
        err.name = "NoSuchKey";
        err.$metadata = { httpStatusCode: 404 };
        throw err;
      },
    } as any;

    let caught: unknown;
    try {
      await downloadObject("test-bucket", "missing.bin", dest, {
        client,
        idleTimeoutMs: 200,
        maxAttempts: 3,
        retryDelayMs: 10,
      });
    } catch (err) {
      caught = err;
    }

    expect(caught).toBeInstanceOf(NonRetriableError);
    expect((caught as Error).message).toContain(
      "The specified key does not exist.",
    );
    expect(calls).toBe(1);
    expect(fs.existsSync(dest)).toBe(false);
  });

  test("fails fast with NonRetriableError on AccessDenied (403)", async () => {
    const dest = tmpPath("forbidden.bin");
    let calls = 0;
    const client = {
      send: async () => {
        calls++;
        const err: any = new Error("Access Denied");
        err.name = "AccessDenied";
        err.$metadata = { httpStatusCode: 403 };
        throw err;
      },
    } as any;

    let caught: unknown;
    try {
      await downloadObject("test-bucket", "forbidden.bin", dest, {
        client,
        idleTimeoutMs: 200,
        maxAttempts: 3,
        retryDelayMs: 10,
      });
    } catch (err) {
      caught = err;
    }

    expect(caught).toBeInstanceOf(NonRetriableError);
    expect((caught as Error).message).toContain("Access Denied");
    expect(calls).toBe(1);
    expect(fs.existsSync(dest)).toBe(false);
  });

  test("retries when download is truncated relative to ContentLength", async () => {
    const dest = tmpPath("truncated.bin");
    let calls = 0;
    const full = Buffer.from("0123456789");
    const client = {
      send: async () => {
        calls++;
        if (calls === 1) {
          return {
            Body: Readable.from([full.subarray(0, 4)]),
            ContentLength: full.length,
          };
        }
        return { Body: Readable.from([full]), ContentLength: full.length };
      },
    } as any;

    await downloadObject("test-bucket", "trunc.bin", dest, {
      client,
      idleTimeoutMs: 500,
      maxAttempts: 2,
      retryDelayMs: 10,
    });

    expect(calls).toBe(2);
    expect(fs.readFileSync(dest)).toEqual(full);
  });
});

describe("putObjectWithTimeout", () => {
  test("aborts a hung upload, retries, and succeeds", async () => {
    let calls = 0;
    let firstAborted = false;
    const client = {
      send: async (_cmd: any, opts?: { abortSignal?: AbortSignal }) => {
        calls++;
        if (calls === 1) {
          return await new Promise((_resolve, reject) => {
            opts?.abortSignal?.addEventListener("abort", () => {
              firstAborted = true;
              reject(opts.abortSignal?.reason || new Error("aborted"));
            });
          });
        }
        return {};
      },
    } as any;

    await putObjectWithTimeout(
      { Bucket: "test-bucket", Key: "chunk.m4s", Body: Buffer.from("abc") },
      { client, timeoutMs: 60, maxAttempts: 2, retryDelayMs: 10 },
    );

    expect(calls).toBe(2);
    expect(firstAborted).toBe(true);
  });

  test("fails fast with NonRetriableError on AccessDenied (403)", async () => {
    let calls = 0;
    const client = {
      send: async () => {
        calls++;
        const err: any = new Error("Access Denied");
        err.name = "AccessDenied";
        err.$metadata = { httpStatusCode: 403 };
        throw err;
      },
    } as any;

    let caught: unknown;
    try {
      await putObjectWithTimeout(
        { Bucket: "test-bucket", Key: "chunk.m4s", Body: Buffer.from("abc") },
        { client, timeoutMs: 200, maxAttempts: 3, retryDelayMs: 10 },
      );
    } catch (err) {
      caught = err;
    }

    expect(caught).toBeInstanceOf(NonRetriableError);
    expect(calls).toBe(1);
  });
});
