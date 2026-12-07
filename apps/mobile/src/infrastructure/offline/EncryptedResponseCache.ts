import { utf8Decode, utf8Encode } from './utf8';

/** Uma resposta guardada: o corpo JSON da API e quando foi salvo (epoch em ms). */
export type CacheEntry = { readonly body: string; readonly savedAt: number };

/** Cache das respostas da API, por usuário e endereço. */
export interface ResponseCache {
  read(key: string): Promise<CacheEntry | null>;
  write(key: string, entry: CacheEntry): Promise<void>;
  /** Apaga tudo (sair da conta): arquivos e chave. */
  clear(): Promise<void>;
}

/** AES-256-GCM; a chave trafega como hex só entre o Keystore e o módulo nativo. */
export interface CipherDriver {
  generateKey(): Promise<string>;
  encrypt(keyHex: string, plaintext: Uint8Array, additionalData: Uint8Array): Promise<string>;
  decrypt(keyHex: string, sealed: string, additionalData: Uint8Array): Promise<Uint8Array>;
  /** Nome do arquivo: hash da chave do cache, para não expor endereços (meses, ids) no disco. */
  digest(text: string): Promise<string>;
}

/** Arquivos do cache (no aparelho, dentro do diretório privado do app). */
export interface CacheFilesDriver {
  read(name: string): Promise<string | null>;
  write(name: string, content: string): Promise<void>;
  remove(name: string): Promise<void>;
  clear(): Promise<void>;
}

export interface KeyStoreDriver {
  getItem(key: string): Promise<string | null>;
  setItem(key: string, value: string): Promise<void>;
  deleteItem(key: string): Promise<void>;
}

/**
 * Cache offline cifrado: cada resposta vira um arquivo com AES-GCM; a chave fica no SecureStore (Keystore).
 * O endereço entra como dado autenticado, então um arquivo trocado de lugar não decifra.
 * Nada é gravado em texto aberto e nada vai para log.
 */
export class EncryptedResponseCache implements ResponseCache {
  private keyHex: string | null = null;
  private creating: Promise<string> | null = null;
  /** Muda a cada `clear`: gravação que começou antes de sair da conta é descartada. */
  private generation = 0;

  constructor(
    private readonly cipher: CipherDriver,
    private readonly files: CacheFilesDriver,
    private readonly keys: KeyStoreDriver,
    private readonly keyName: string,
  ) {}

  async read(key: string): Promise<CacheEntry | null> {
    try {
      const name = await this.cipher.digest(key);
      const sealed = await this.files.read(name);
      if (sealed === null) return null;
      const keyHex = await this.currentKey(false);
      if (keyHex === null) return null;
      try {
        const plain = await this.cipher.decrypt(keyHex, sealed, utf8Encode(key));
        const parsed: unknown = JSON.parse(utf8Decode(plain));
        if (!isEntry(parsed)) throw new Error('formato');
        return parsed;
      } catch {
        // Chave nova (ex.: dados de antes de reinstalar) ou arquivo corrompido: descarta.
        await this.files.remove(name).catch(() => {});
        return null;
      }
    } catch {
      return null;
    }
  }

  async write(key: string, entry: CacheEntry): Promise<void> {
    const generation = this.generation;
    const keyHex = await this.currentKey(true);
    if (keyHex === null || generation !== this.generation) return;
    const [name, sealed] = await Promise.all([
      this.cipher.digest(key),
      this.cipher.encrypt(keyHex, utf8Encode(JSON.stringify(entry)), utf8Encode(key)),
    ]);
    if (generation !== this.generation) return;
    await this.files.write(name, sealed);
  }

  async clear(): Promise<void> {
    this.generation++;
    this.keyHex = null;
    await Promise.all([
      this.files.clear().catch(() => {}),
      this.keys.deleteItem(this.keyName).catch(() => {}),
    ]);
  }

  private async currentKey(create: boolean): Promise<string | null> {
    if (this.keyHex) return this.keyHex;
    const saved = await this.keys.getItem(this.keyName);
    if (saved) {
      this.keyHex = saved;
      return saved;
    }
    if (!create) return null;
    // Duas gravações ao mesmo tempo criam uma chave só.
    this.creating ??= (async () => {
      const generated = await this.cipher.generateKey();
      await this.keys.setItem(this.keyName, generated);
      return generated;
    })().finally(() => {
      this.creating = null;
    });
    this.keyHex = await this.creating;
    return this.keyHex;
  }
}

const isEntry = (value: unknown): value is CacheEntry =>
  typeof value === 'object' &&
  value !== null &&
  typeof (value as CacheEntry).body === 'string' &&
  typeof (value as CacheEntry).savedAt === 'number';
