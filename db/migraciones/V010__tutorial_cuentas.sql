-- Las cuentas existentes ya conocen el sistema. Las nuevas comienzan con la guía pendiente.
ALTER TABLE user_account ADD COLUMN tutorial_pendiente boolean NOT NULL DEFAULT false;
ALTER TABLE user_account ALTER COLUMN tutorial_pendiente SET DEFAULT true;
