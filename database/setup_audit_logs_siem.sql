-- ============================================================================
-- Script de mise en conformité Audit Log & Vue SQL SIEM (QRadar / SOC)
-- Base : odcawslearning (MySQL 8 / AWS RDS)
-- Format imposé par la checklist : id, actor_id, action, date_action, created_at
-- ============================================================================

-- 1. S'assurer que user_id est nullable afin de préserver les logs lors de la suppression d'un compte
ALTER TABLE activity_logs
    MODIFY COLUMN user_id BIGINT NULL;

-- 2. Ajouter les colonnes attendues par le format SOC si elles n'ont pas encore été créées par Hibernate
-- (Exécuter uniquement si les colonnes n'existent pas encore ; MySQL 8 ne supporte pas ADD COLUMN IF NOT EXISTS)
-- ALTER TABLE activity_logs ADD COLUMN actor_id BIGINT NULL;
-- ALTER TABLE activity_logs ADD COLUMN date_action DATETIME NULL;
-- ALTER TABLE activity_logs ADD COLUMN ip_address VARCHAR(64) NULL;
-- ALTER TABLE activity_logs ADD COLUMN status VARCHAR(20) DEFAULT 'SUCCESS';

-- 3. Rétro-alimenter les enregistrements historiques existants
UPDATE activity_logs
SET actor_id = user_id
WHERE actor_id IS NULL AND user_id IS NOT NULL;

UPDATE activity_logs
SET date_action = created_at
WHERE date_action IS NULL AND created_at IS NOT NULL;

UPDATE activity_logs
SET status = 'SUCCESS'
WHERE status IS NULL;

-- 4. Vue SQL STRICTE conforme à la checklist (exactement les 5 champs attendus)
-- Utilisable directement par le collecteur QRadar JDBC (polling sur id ou date_action / created_at)
CREATE OR REPLACE VIEW v_audit_logs_siem AS
SELECT
    id,
    COALESCE(actor_id, user_id) AS actor_id,
    action,
    COALESCE(date_action, created_at) AS date_action,
    created_at
FROM activity_logs;

-- 5. Vue SQL enrichie (optionnelle, si le SOC souhaite aussi l'IP, la ressource et le statut)
CREATE OR REPLACE VIEW v_audit_logs_complet AS
SELECT
    id,
    COALESCE(actor_id, user_id) AS actor_id,
    action,
    COALESCE(date_action, created_at) AS date_action,
    created_at,
    userName AS actor_name,
    created_by AS actor_email,
    resource,
    status,
    ip_address,
    details
FROM activity_logs;

-- 6. Exemple de compte MySQL lecture seule dédié au collecteur SIEM QRadar (à adapter et exécuter par le DBA)
-- CREATE USER 'qradar_audit_reader'@'%' IDENTIFIED BY '<MOT_DE_PASSE_FORT_A_DEFINIR>';
-- GRANT SELECT ON odcawslearning.v_audit_logs_siem TO 'qradar_audit_reader'@'%';
-- GRANT SELECT ON odcawslearning.v_audit_logs_complet TO 'qradar_audit_reader'@'%';
-- FLUSH PRIVILEGES;
