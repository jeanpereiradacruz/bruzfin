import {
  AESEncryptionKey,
  AESKeySize,
  AESSealedData,
  aesDecryptAsync,
  aesEncryptAsync,
  CryptoDigestAlgorithm,
  digestStringAsync,
} from 'expo-crypto';
import { Directory, File, Paths } from 'expo-file-system';
import type { CacheFilesDriver, CipherDriver } from './EncryptedResponseCache';

export const expoCipherDriver: CipherDriver = {
  generateKey: async () => (await AESEncryptionKey.generate(AESKeySize.AES256)).encoded('hex'),
  encrypt: async (keyHex, plaintext, additionalData) => {
    const key = await AESEncryptionKey.import(keyHex, 'hex');
    const sealed = await aesEncryptAsync(plaintext, key, { additionalData });
    return sealed.combined('base64');
  },
  decrypt: async (keyHex, sealed, additionalData) => {
    const key = await AESEncryptionKey.import(keyHex, 'hex');
    return aesDecryptAsync(AESSealedData.fromCombined(sealed), key, {
      output: 'bytes',
      additionalData,
    });
  },
  digest: (text) => digestStringAsync(CryptoDigestAlgorithm.SHA256, text),
};

/** Arquivos em `<documentos do app>/offline-cache`: área privada do app, apagada ao desinstalar. */
export const expoCacheFilesDriver = (): CacheFilesDriver => {
  const directory = () => new Directory(Paths.document, 'offline-cache');
  const file = (name: string) => new File(directory(), name);
  return {
    read: async (name) => {
      const f = file(name);
      return f.exists ? f.text() : null;
    },
    write: async (name, content) => {
      const dir = directory();
      if (!dir.exists) dir.create({ intermediates: true, idempotent: true });
      file(name).write(content);
    },
    remove: async (name) => {
      const f = file(name);
      if (f.exists) f.delete();
    },
    clear: async () => {
      const dir = directory();
      if (dir.exists) dir.delete();
    },
  };
};
