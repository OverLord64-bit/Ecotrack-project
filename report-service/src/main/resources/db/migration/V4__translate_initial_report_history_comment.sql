UPDATE report_history
SET comment = 'Création du signalement'
WHERE comment = 'Initial status recorded during history activation'
  AND changed_by = 'SYSTEM'
  AND old_status IS NULL;