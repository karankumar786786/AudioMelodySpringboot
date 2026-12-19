/**
 * S3 helpers: file download, ek file delete, poora prefix (folder) delete, aur ek job ki saari
 * cloud files saaf karna. Media pipeline ke functions aur cleanup isko use karte hain.
 */
import {
  S3Client,
  GetObjectCommand,
  PutObjectCommand,
  type PutObjectCommandInput,
  DeleteObjectCommand,
  ListObjectsV2Command,
  DeleteObjectsCommand,
  type ListObjectsV2CommandOutput,
  type _Object,
} from "@aws-sdk/client-s3";
import { Readable } from "node:stream";
import * as fs from "node:fs";
import { NonRetriableError } from "inngest";
import { config } from "dotenv";
config();

// Default AWS S3 hai; AWS_ENDPOINT_URL_S3 diya ho (local mock / custom S3) to path-style + endpoint override.
const region = process.env.AWS_REGION || "ap-south-1";
const endpoint = process.env.AWS_ENDPOINT_URL_S3 || undefined;
const accessKeyId = process.env.AWS_ACCESS_KEY_ID || "";
const secretAccessKey = process.env.AWS_SECRET_ACCESS_KEY || "";

export const s3Client = new S3Client({
  region,
  endpoint,
  forcePathStyle: Boolean(endpoint),
  maxAttempts: 3,
  credentials: {
    accessKeyId,
    secretAccessKey,
  },
});

const DEFAULT_DOWNLOAD_IDLE_TIMEOUT_MS =
  Number(process.env.S3_DOWNLOAD_IDLE_TIMEOUT_MS) || 30_000;
const DEFAULT_DOWNLOAD_MAX_ATTEMPTS =
  Number(process.env.S3_DOWNLOAD_MAX_ATTEMPTS) || 3;
const DEFAULT_DOWNLOAD_RETRY_DELAY_MS = 1_000;

export interface DownloadObjectOptions {
  client?: Pick<S3Client, "send">;
  idleTimeoutMs?: number;
  maxAttempts?: number;
  retryDelayMs?: number;
}

function isNonRetriableS3Error(err: any): boolean {
  const status = err?.$metadata?.httpStatusCode;
  const name = err?.name || "";
  return (
    status === 403 ||
    status === 404 ||
    name === "NoSuchKey" ||
    name === "AccessDenied"
  );
}

function removeFileQuietly(filePath: string): void {
  try {
    if (fs.existsSync(filePath)) fs.unlinkSync(filePath);
  } catch {
    // Ignore cleanup errors for partial temp files.
  }
}

async function downloadObjectOnce(
  client: Pick<S3Client, "send">,
  bucket: string,
  key: string,
  downloadPath: string,
  idleTimeoutMs: number,
): Promise<void> {
  const controller = new AbortController();
  let timer: ReturnType<typeof setTimeout> | undefined;
  let stream: Readable | undefined;
  let writeStream: fs.WriteStream | undefined;
  let timedOut = false;

  const resetTimer = () => {
    if (timer) clearTimeout(timer);
    timer = setTimeout(() => {
      timedOut = true;
      const timeoutErr = new Error(
        `S3 download stalled for ${idleTimeoutMs}ms (bucket=${bucket}, key=${key})`,
      );
      timeoutErr.name = "S3DownloadTimeoutError";
      controller.abort(timeoutErr);
      stream?.destroy(timeoutErr);
    }, idleTimeoutMs);
  };

  try {
    resetTimer();
    const command = new GetObjectCommand({
      Bucket: bucket,
      Key: key,
    });
    const response = await client.send(command, {
      abortSignal: controller.signal,
    });
    if (!response.Body) {
      throw new Error(`S3 GetObject returned empty body for key ${key}`);
    }

    stream = response.Body as Readable;
    writeStream = fs.createWriteStream(downloadPath);
    const ws = writeStream;
    let writeError: Error | undefined;
    const writeErrorPromise = new Promise<never>((_, reject) => {
      ws.once("error", (err) => {
        writeError = err;
        reject(err);
      });
    });
    // Prevent unhandled rejection if writeStream errors before/outside await.
    writeErrorPromise.catch(() => {});

    let bytesReceived = 0;
    const expectedLength =
      !response.ContentEncoding &&
      typeof response.ContentLength === "number" &&
      response.ContentLength > 0
        ? response.ContentLength
        : undefined;

    for await (const chunk of stream) {
      if (writeError) throw writeError;
      resetTimer();
      const buf = Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk);
      bytesReceived += buf.length;
      if (!ws.write(buf)) {
        await Promise.race([
          new Promise<void>((resolve) => ws.once("drain", resolve)),
          writeErrorPromise,
        ]);
      }
    }

    if (writeError) throw writeError;
    if (timedOut) {
      throw new Error(
        `S3 download stalled for ${idleTimeoutMs}ms (bucket=${bucket}, key=${key})`,
      );
    }

    await new Promise<void>((resolve, reject) => {
      if (writeError) return reject(writeError);
      ws.once("error", reject);
      ws.end(() => (writeError ? reject(writeError) : resolve()));
    });

    if (expectedLength !== undefined && bytesReceived !== expectedLength) {
      throw new Error(
        `S3 download truncated for key ${key}: expected ${expectedLength} bytes, got ${bytesReceived}`,
      );
    }
  } catch (err) {
    if (timer) clearTimeout(timer);
    timer = undefined;
    controller.abort();
    stream?.destroy();
    writeStream?.destroy();
    removeFileQuietly(downloadPath);
    throw err;
  } finally {
    if (timer) clearTimeout(timer);
  }
}

/**
 * S3 se file download karke downloadPath pe likho (stream se, taaki badi file bhi RAM me na bhare).
 * Har chunk pe idle timeout reset hota hai; stall/network error pe socket abort karke partial file
 * hata ke retry karta hai. Body khaali ho ya sab attempts fail hon to error phenkta hai.
 */
export async function downloadObject(
  bucket: string,
  key: string,
  downloadPath: string,
  options: DownloadObjectOptions = {},
): Promise<void> {
  const client = options.client ?? s3Client;
  const idleTimeoutMs =
    options.idleTimeoutMs ?? DEFAULT_DOWNLOAD_IDLE_TIMEOUT_MS;
  const maxAttempts = Math.max(
    1,
    options.maxAttempts ?? DEFAULT_DOWNLOAD_MAX_ATTEMPTS,
  );
  const retryDelayMs = options.retryDelayMs ?? DEFAULT_DOWNLOAD_RETRY_DELAY_MS;

  let lastError: unknown;
  for (let attempt = 1; attempt <= maxAttempts; attempt++) {
    try {
      await downloadObjectOnce(
        client,
        bucket,
        key,
        downloadPath,
        idleTimeoutMs,
      );
      return;
    } catch (err: any) {
      lastError = err;
      if (isNonRetriableS3Error(err)) {
        throw new NonRetriableError(
          err?.message || `Non-retriable S3 error for ${bucket}/${key}`,
          { cause: err },
        );
      }
      if (attempt >= maxAttempts) {
        throw err;
      }
      const delayMs = retryDelayMs * attempt;
      console.warn(
        `[S3] Download attempt ${attempt}/${maxAttempts} failed for ${bucket}/${key}: ${err?.message || err}. Retrying in ${delayMs}ms...`,
      );
      await new Promise((resolve) => setTimeout(resolve, delayMs));
    }
  }
  throw lastError;
}

const DEFAULT_UPLOAD_TIMEOUT_MS =
  Number(process.env.S3_UPLOAD_TIMEOUT_MS) || 30_000;
const DEFAULT_UPLOAD_MAX_ATTEMPTS =
  Number(process.env.S3_UPLOAD_MAX_ATTEMPTS) || 10;
const DEFAULT_UPLOAD_RETRY_DELAY_MS = 1_000;

export interface UploadObjectOptions {
  client?: Pick<S3Client, "send">;
  timeoutMs?: number;
  maxAttempts?: number;
  retryDelayMs?: number;
}

/**
 * S3 pe PutObject timeout + AbortController + retry ke saath chalao.
 * Socket network switch ya stall ki wajah se atak jaaye to abort karke retry karta hai,
 * taaki worker slots hamesha ke liye block na hon.
 */
export async function putObjectWithTimeout(
  params: PutObjectCommandInput,
  options: UploadObjectOptions = {},
): Promise<void> {
  const client = options.client ?? s3Client;
  const timeoutMs = options.timeoutMs ?? DEFAULT_UPLOAD_TIMEOUT_MS;
  const maxAttempts = Math.max(
    1,
    options.maxAttempts ?? DEFAULT_UPLOAD_MAX_ATTEMPTS,
  );
  const retryDelayMs = options.retryDelayMs ?? DEFAULT_UPLOAD_RETRY_DELAY_MS;

  let lastError: unknown;
  for (let attempt = 1; attempt <= maxAttempts; attempt++) {
    const controller = new AbortController();
    const timer = setTimeout(() => {
      const timeoutErr = new Error(
        `S3 upload timed out after ${timeoutMs}ms (bucket=${params.Bucket}, key=${params.Key})`,
      );
      timeoutErr.name = "S3UploadTimeoutError";
      controller.abort(timeoutErr);
    }, timeoutMs);

    try {
      await client.send(new PutObjectCommand(params), {
        abortSignal: controller.signal,
      });
      return;
    } catch (err: any) {
      lastError = err;
      if (isNonRetriableS3Error(err)) {
        throw new NonRetriableError(
          err?.message ||
            `Non-retriable S3 upload error for ${params.Bucket}/${params.Key}`,
          { cause: err },
        );
      }
      if (attempt >= maxAttempts) {
        throw err;
      }
      const delayMs = retryDelayMs * attempt;
      console.warn(
        `[S3] Upload attempt ${attempt}/${maxAttempts} failed for ${params.Bucket}/${params.Key}: ${err?.message || err}. Retrying in ${delayMs}ms...`,
      );
      await new Promise((resolve) => setTimeout(resolve, delayMs));
    } finally {
      clearTimeout(timer);
    }
  }
  throw lastError;
}

/** S3 se ek file delete karo. Fail ho to error phenkta hai. */
export async function deleteObject(bucket: string, key: string): Promise<void> {
  const command = new DeleteObjectCommand({
    Bucket: bucket,
    Key: key,
  });
  await s3Client.send(command);
}

/**
 * Ek prefix se shuru hone wali saari files delete karo (jaise audios/<songId>/ ke saare HLS/DASH chunks).
 * S3 ek baar me 1000 tak hi list karta hai, isliye ContinuationToken se page-by-page chalte hain.
 * Error aaye to sirf warning - phenkta nahi.
 */
export async function deletePrefix(
  bucket: string,
  prefix: string,
): Promise<void> {
  try {
    let continuationToken: string | undefined = undefined;
    do {
      const listCommand = new ListObjectsV2Command({
        Bucket: bucket,
        Prefix: prefix,
        ContinuationToken: continuationToken,
      });
      const listed: ListObjectsV2CommandOutput =
        await s3Client.send(listCommand);
      if (listed.Contents && listed.Contents.length > 0) {
        const keysToDelete = listed.Contents.map(
          (item: _Object) => item.Key,
        ).filter((k): k is string => typeof k === "string" && k.length > 0);

        if (keysToDelete.length > 0) {
          const deleteCommand = new DeleteObjectsCommand({
            Bucket: bucket,
            Delete: {
              Objects: keysToDelete.map((Key) => ({ Key })),
            },
          });
          await s3Client.send(deleteCommand);
        }
      }
      continuationToken = listed.NextContinuationToken;
    } while (continuationToken);
  } catch (err: any) {
    console.warn(
      `[S3] Error deleting prefix ${prefix} from bucket ${bucket}:`,
      err.message || err,
    );
  }
}

/**
 * Ek job ki saari cloud files saaf karo: production S3 ke (aadhe ya poore) transcoded chunks
 * (audios/, videos/) aur temp S3 ki raw uploads. Temp wale deletes ke errors chupchap ignore.
 */
export async function purgeJobCloudArtifacts(params: {
  jobId: string;
  songId?: string;
  tempSongKey?: string;
  tempVideoKey?: string;
  songKey?: string;
  fullVideoKey?: string;
}): Promise<void> {
  const prodBucket =
    process.env.PRODUCTION_BUCKET_NAME || "one-melody-one-org-prod";
  const tempBucket = process.env.TEMP_BUCKET_NAME || "one-melody-one-org-temp";

  console.log(
    `[S3 PURGE] Purging cloud artifacts for job ${params.jobId} (songId: ${params.songId})...`,
  );

  // 1. Production S3 ke chunks hatao (audios/<songId>, videos/<songId>, wagairah)
  if (params.songId) {
    const basePath = process.env.BASE_PATH || "audios";
    const videoBasePath = process.env.VIDEO_BASE_PATH || "videos";
    await deletePrefix(prodBucket, `${basePath}/${params.songId}`);
    await deletePrefix(prodBucket, `${videoBasePath}/${params.songId}`);
    await deletePrefix(prodBucket, params.songId);
  }
  if (params.songKey) {
    await deletePrefix(prodBucket, params.songKey);
  }
  if (params.fullVideoKey) {
    await deletePrefix(prodBucket, params.fullVideoKey);
  }

  // 2. Temp S3 ki source files hatao (tempSongKey, tempVideoKey, temp prefixes)
  if (params.tempSongKey) {
    await deleteObject(tempBucket, params.tempSongKey).catch(() => {});
    await deletePrefix(tempBucket, params.tempSongKey).catch(() => {});
  }
  if (params.tempVideoKey) {
    await deleteObject(tempBucket, params.tempVideoKey).catch(() => {});
    await deletePrefix(tempBucket, params.tempVideoKey).catch(() => {});
  }
  if (params.songId) {
    await deletePrefix(tempBucket, params.songId).catch(() => {});
  }
  if (params.jobId) {
    await deletePrefix(tempBucket, params.jobId).catch(() => {});
  }
  console.log(`[S3 PURGE] Completed S3 purge for job ${params.jobId}`);
}
