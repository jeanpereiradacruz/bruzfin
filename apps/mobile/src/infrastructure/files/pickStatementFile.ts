import type { ImportFile } from '@bruzfin/core';
import { getDocumentAsync } from 'expo-document-picker';

/** Tipos que o seletor do Android oferece; alguns bancos mandam CSV/OFX como texto ou binário genérico. */
const TYPES = [
  'text/csv',
  'text/comma-separated-values',
  'text/plain',
  'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  'application/vnd.ms-excel',
  'application/x-ofx',
  'application/ofx',
  'application/octet-stream',
];

/** Abre o seletor do sistema; `null` se a pessoa cancelar. O arquivo é copiado para o cache do app. */
export const pickStatementFile = async (): Promise<ImportFile | null> => {
  const result = await getDocumentAsync({
    type: TYPES,
    copyToCacheDirectory: true,
    multiple: false,
  });
  const asset = result.canceled ? undefined : result.assets[0];
  if (!asset) return null;
  return {
    uri: asset.uri,
    name: asset.name,
    mimeType: asset.mimeType ?? null,
    size: asset.size ?? null,
  };
};
