import { api } from '../../shared/api/client';

/**
 * Télécharge la pièce jointe d'une justification d'absence via Axios
 * (l'access token est ajouté par l'intercepteur et le refresh de session est géré),
 * puis déclenche l'enregistrement navigateur.
 */
export async function downloadAbsenceAttachment(absenceId: number, fileName: string): Promise<void> {
  const response = await api.get<Blob>(`/absences/${absenceId}/justification/attachment`, { responseType: 'blob' });
  const url = URL.createObjectURL(new Blob([response.data]));
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName || `justificatif-absence-${absenceId}`;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 2000);
}
