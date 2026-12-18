import type { ImportFile } from '@bruzfin/core';
import { File } from 'expo-file-system';

/**
 * Parte do FormData com o arquivo escolhido. O `fetch` global do Expo (`expo/fetch`) não aceita o
 * `{ uri, name, type }` do React Native clássico (falha antes de sair do celular); aceita o `File` do
 * expo-file-system, que implementa `Blob` e é lido do cache do app na hora do envio.
 */
export const statementUpload = (file: ImportFile): Blob => new File(file.uri) as unknown as Blob;
