package com.ems.document.storage;

/**
 * Abstraction du stockage des fichiers (implémentation locale par défaut, S3/MinIO envisageable plus tard).
 */
public interface FileStorageService {

    /**
     * Stocke un contenu et retourne la clé de stockage.
     */
    String store(String key, byte[] content);

    byte[] load(String key);

    void delete(String key);
}
