import { api } from '../../shared/api/client';

/**
 * Télécharge un document PDF protégé via Axios (l'access token est ajouté par l'intercepteur,
 * et le refresh de session est géré automatiquement), puis déclenche l'enregistrement navigateur.
 */
export async function downloadDocument(documentId: number, fileName: string): Promise<void> {
  const response = await api.get<Blob>(`/documents/${documentId}/download`, { responseType: 'blob' });
  const blob = new Blob([response.data], { type: 'application/pdf' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName || `document-${documentId}.pdf`;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 2000);
}
