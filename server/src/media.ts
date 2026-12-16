import { mkdirSync, readdirSync, rmSync, statSync } from 'node:fs';
import { createReadStream, createWriteStream } from 'node:fs';
import { join } from 'node:path';
import type { Readable } from 'node:stream';
import { pipeline } from 'node:stream/promises';

/**
 * Encrypted photos, videos, voice notes and files, one file each on local disk. The phone
 * encrypts before upload and sends the key inside the (encrypted) message, so these bytes are
 * unreadable here. Everything is deleted after 7 days by the server's sweep.
 */
export class MediaFiles {
  readonly dir: string;

  constructor(dir: string) {
    this.dir = dir;
    mkdirSync(dir, { recursive: true });
  }

  private path(id: string) { return join(this.dir, id); }

  /** Streams [body] to disk, stopping at [maxBytes]; returns the size, or -1 when too big. */
  async save(id: string, body: Readable, maxBytes: number): Promise<number> {
    let size = 0;
    let tooBig = false;
    const counter = async function* (src: Readable) {
      for await (const chunk of src) {
        size += (chunk as Buffer).length;
        if (size > maxBytes) { tooBig = true; return; }
        yield chunk;
      }
    };
    await pipeline(body, counter, createWriteStream(this.path(id)));
    if (tooBig) { this.remove(id); return -1; }
    return size;
  }

  open(id: string): Readable { return createReadStream(this.path(id)); }

  remove(id: string) { rmSync(this.path(id), { force: true }); }

  /** Files with no row any more (e.g. after a crash mid-upload) and older than [maxAgeMs]. */
  removeStray(known: (id: string) => boolean, olderThan: number) {
    for (const name of readdirSync(this.dir)) {
      if (known(name)) continue;
      try { if (statSync(this.path(name)).mtimeMs < olderThan) this.remove(name); } catch { /* gone */ }
    }
  }
}
