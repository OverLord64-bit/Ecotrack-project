import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { api, ApiError } from '../api/client';
import type { NewReport, WasteCategory } from '../api/types';
import { WASTE_CATEGORIES } from '../api/types';

const categoryLabels: Record<WasteCategory, string> = {
  HOUSEHOLD: 'Déchets ménagers',
  BULKY: 'Encombrants',
  CONSTRUCTION: 'Déchets de construction',
  OTHER: 'Autres déchets'
};

export function NewReportPage() {
  const navigate = useNavigate();

  const [reporterName, setReporterName] = useState('');
  const [description, setDescription] = useState('');
  const [wasteCategory, setWasteCategory] = useState<WasteCategory>('HOUSEHOLD');
  const [address, setAddress] = useState('');
  const [latitude, setLatitude] = useState('');
  const [longitude, setLongitude] = useState('');
  const [photo, setPhoto] = useState<File | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');

  function locateMe() {
    setError('');

    if (!navigator.geolocation) {
      setError('La géolocalisation n’est pas disponible sur ce navigateur.');
      return;
    }

    navigator.geolocation.getCurrentPosition(
      (position) => {
        setLatitude(position.coords.latitude.toString());
        setLongitude(position.coords.longitude.toString());
      },
      () => setError('Impossible de récupérer votre position. Vous pouvez saisir les coordonnées manuellement.'),
      { enableHighAccuracy: true, timeout: 10000 }
    );
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError('');
    setMessage('');

    const lat = Number(latitude);
    const lng = Number(longitude);

    if (!Number.isFinite(lat) || !Number.isFinite(lng) ||
        latitude.trim() === '' || longitude.trim() === '') {
      setError('Veuillez renseigner des coordonnées géographiques valides.');
      return;
    }

    if (lat < -90 || lat > 90 || lng < -180 || lng > 180) {
      setError('Les coordonnées saisies ne sont pas valides.');
      return;
    }

    if (photo && !photo.type.startsWith('image/')) {
      setError('Le fichier sélectionné doit être une image.');
      return;
    }

    const payload: NewReport = {
      reporterName: reporterName.trim() || undefined,
      description: description.trim(),
      wasteCategory,
      latitude: lat,
      longitude: lng,
      address: address.trim() || undefined
    };

    setLoading(true);

    try {
      const created = await api.createReport(payload);

      if (photo) {
        try {
          await api.uploadPhoto(created.id, photo);
        } catch {
          setMessage('Le signalement a été créé, mais la photo n’a pas pu être envoyée.');
          navigate(`/reports/${created.id}`, {
            state: { notice: 'Signalement créé. L’envoi de la photo a échoué.' }
          });
          return;
        }
      }

      navigate(`/reports/${created.id}`, {
        state: { notice: 'Votre signalement a été envoyé avec succès.' }
      });
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.details.length ? err.details.join(' ') : err.message);
      } else {
        setError(err instanceof Error ? err.message : 'Une erreur est survenue lors de l’envoi.');
      }
    } finally {
      setLoading(false);
    }
  }

  return (
    <section className="citizen-page">
      <div className="citizen-page-heading">
        <span className="citizen-eyebrow">Espace citoyen</span>
        <h1>Signaler un dépôt de déchets</h1>
        <p>Décrivez le problème et indiquez son emplacement pour contribuer à garder votre ville propre.</p>
      </div>

      <form className="citizen-card citizen-form" onSubmit={handleSubmit}>
        {error && <div className="citizen-alert citizen-alert-error" role="alert">{error}</div>}
        {message && <div className="citizen-alert" role="status">{message}</div>}

        <div className="citizen-form-grid">
          <label>
            Votre nom <span className="citizen-optional">(facultatif)</span>
            <input
              value={reporterName}
              onChange={(event) => setReporterName(event.target.value)}
              maxLength={120}
              placeholder="Nom et prénom"
            />
          </label>

          <label>
            Catégorie de déchets
            <select
              value={wasteCategory}
              onChange={(event) => setWasteCategory(event.target.value as WasteCategory)}
            >
              {WASTE_CATEGORIES.map((category) => (
                <option key={category} value={category}>{categoryLabels[category]}</option>
              ))}
            </select>
          </label>
        </div>

        <label>
          Description du problème
          <textarea
            value={description}
            onChange={(event) => setDescription(event.target.value)}
            required
            minLength={5}
            maxLength={2000}
            rows={5}
            placeholder="Décrivez le dépôt de déchets et son environnement..."
          />
        </label>

        <div className="citizen-section-title">
          <div>
            <h2>Emplacement</h2>
            <p>Autorisez la géolocalisation ou saisissez les coordonnées.</p>
          </div>
          <button type="button" className="citizen-button citizen-button-light" onClick={locateMe}>
            Utiliser ma position
          </button>
        </div>

        <label>
          Adresse ou indication du lieu <span className="citizen-optional">(facultatif)</span>
          <input
            value={address}
            onChange={(event) => setAddress(event.target.value)}
            maxLength={300}
            placeholder="Quartier, rue, repère..."
          />
        </label>

        <div className="citizen-form-grid">
          <label>
            Latitude
            <input
              type="number"
              step="any"
              required
              value={latitude}
              onChange={(event) => setLatitude(event.target.value)}
              placeholder="Ex. 35.7643"
            />
          </label>
          <label>
            Longitude
            <input
              type="number"
              step="any"
              required
              value={longitude}
              onChange={(event) => setLongitude(event.target.value)}
              placeholder="Ex. 10.8113"
            />
          </label>
        </div>

        <label>
          Photo du dépôt <span className="citizen-optional">(facultatif)</span>
          <input
            type="file"
            accept="image/*"
            onChange={(event) => setPhoto(event.target.files?.[0] ?? null)}
          />
          {photo && <span className="citizen-file-name">{photo.name}</span>}
        </label>

        <div className="citizen-form-footer">
          <p>Vérifiez les informations avant d’envoyer votre signalement.</p>
          <button className="citizen-button" type="submit" disabled={loading}>
            {loading ? 'Envoi en cours...' : 'Envoyer le signalement'}
          </button>
        </div>
      </form>
    </section>
  );
}