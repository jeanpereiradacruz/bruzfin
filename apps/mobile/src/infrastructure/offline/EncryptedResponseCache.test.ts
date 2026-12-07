import {
  type CacheFilesDriver,
  type CipherDriver,
  EncryptedResponseCache,
  type KeyStoreDriver,
} from './EncryptedResponseCache';
import { utf8Decode, utf8Encode } from './utf8';

const toHex = (bytes: Uint8Array) =>
  Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
const fromHex = (hex: string) =>
  Uint8Array.from(hex.match(/../g) ?? [], (h) => Number.parseInt(h, 16));

/** Cifra de mentira, mas com a mesma forma: depende da chave e do dado autenticado. */
const fakeCipher = (): CipherDriver & { keysGenerated: number } => {
  const driver = {
    keysGenerated: 0,
    generateKey: async () => `key-${++driver.keysGenerated}`,
    encrypt: async (key: string, plain: Uint8Array, aad: Uint8Array) =>
      `${key}|${utf8Decode(aad)}|${toHex(plain).split('').reverse().join('')}`,
    decrypt: async (key: string, sealed: string, aad: Uint8Array) => {
      const [k, a, data] = sealed.split('|');
      if (k !== key || a !== utf8Decode(aad)) throw new Error('falha de autenticação');
      return fromHex((data ?? '').split('').reverse().join(''));
    },
    digest: async (text: string) => `h${toHex(utf8Encode(text))}`,
  };
  return driver;
};

const memoryFiles = () => {
  const files = new Map<string, string>();
  const driver: CacheFilesDriver = {
    read: async (name) => files.get(name) ?? null,
    write: async (name, content) => {
      files.set(name, content);
    },
    remove: async (name) => {
      files.delete(name);
    },
    clear: async () => files.clear(),
  };
  return { files, driver };
};

const memoryKeys = () => {
  const items = new Map<string, string>();
  const driver: KeyStoreDriver = {
    getItem: async (k) => items.get(k) ?? null,
    setItem: async (k, v) => {
      items.set(k, v);
    },
    deleteItem: async (k) => {
      items.delete(k);
    },
  };
  return { items, driver };
};

const setup = () => {
  const cipher = fakeCipher();
  const files = memoryFiles();
  const keys = memoryKeys();
  const cache = new EncryptedResponseCache(cipher, files.driver, keys.driver, 'cache-key');
  return { cipher, files, keys, cache };
};

const body = JSON.stringify([{ name: 'Mercado São João', amount: '214.37' }]);

describe('EncryptedResponseCache', () => {
  it('guarda cifrado com chave no Keystore e devolve igual', async () => {
    const { cache, files, keys } = setup();
    await cache.write('user-1:/api/v1/transactions?month=2026-12', { body, savedAt: 42 });

    expect(keys.items.get('cache-key')).toBe('key-1');
    const [name, stored] = [...files.files.entries()][0] ?? [];
    // Nem o endereço nem os dados aparecem em texto aberto no disco.
    expect(name).not.toContain('transactions');
    expect(stored).not.toContain('Mercado');
    expect(stored).not.toContain('214.37');
    expect(await cache.read('user-1:/api/v1/transactions?month=2026-12')).toEqual({
      body,
      savedAt: 42,
    });
  });

  it('acentos sobrevivem à ida e volta em UTF-8', () => {
    const text = 'Pão de Mel · ▼ − R$ 1.234,56 🙂';
    expect(utf8Decode(utf8Encode(text))).toBe(text);
  });

  it('arquivo de outro endereço ou de outra chave não decifra e é descartado', async () => {
    const { cache, files, keys } = setup();
    await cache.write('user-1:/a', { body, savedAt: 1 });
    await cache.write('user-1:/b', { body: '[]', savedAt: 2 });
    const [nameA, nameB] = [...files.files.keys()];
    // Troca os arquivos de lugar: o dado autenticado (endereço) não confere.
    const a = files.files.get(nameA as string) as string;
    files.files.set(nameA as string, files.files.get(nameB as string) as string);
    files.files.set(nameB as string, a);
    expect(await cache.read('user-1:/a')).toBeNull();
    expect(files.files.has(nameA as string)).toBe(false);

    keys.items.set('cache-key', 'outra-chave');
    const fresh = new EncryptedResponseCache(fakeCipher(), files.driver, keys.driver, 'cache-key');
    expect(await fresh.read('user-1:/b')).toBeNull();
  });

  it('sem chave ainda, ler não cria uma', async () => {
    const { cache, keys } = setup();
    expect(await cache.read('user-1:/a')).toBeNull();
    expect(keys.items.size).toBe(0);
  });

  it('limpar apaga arquivos e chave; gravação em andamento ao sair é descartada', async () => {
    const { cache, files, keys, cipher } = setup();
    await cache.write('user-1:/a', { body, savedAt: 1 });

    const pending = cache.write('user-1:/b', { body, savedAt: 2 });
    await cache.clear();
    await pending;

    expect(files.files.size).toBe(0);
    expect(keys.items.size).toBe(0);
    await cache.write('user-2:/a', { body: '[]', savedAt: 3 });
    expect(cipher.keysGenerated).toBe(2);
    expect(await cache.read('user-1:/a')).toBeNull();
  });

  it('gravações simultâneas usam uma chave só', async () => {
    const { cache, cipher } = setup();
    await Promise.all([
      cache.write('u:/a', { body, savedAt: 1 }),
      cache.write('u:/b', { body, savedAt: 1 }),
    ]);
    expect(cipher.keysGenerated).toBe(1);
    expect(await cache.read('u:/a')).not.toBeNull();
    expect(await cache.read('u:/b')).not.toBeNull();
  });
});
