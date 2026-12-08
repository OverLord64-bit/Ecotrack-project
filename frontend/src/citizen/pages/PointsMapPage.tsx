import { useEffect, useState } from 'react';
import { citizenApi as api } from '../api';
import type { CollectionPoint } from '../types';

function mapUrl(points: CollectionPoint[]) {
  const active = points.filter((point) => point.active);
  if (active.length === 0) return '';

  const latitudes = active.map((point) => point.latitude);
  const longitudes = active.map((point) => point.longitude);

  const minLat = Math.min(...latitudes);
  const maxLat = Math.max(...latitudes);
  const minLng = Math.min(...longitudes);
  const maxLng = Math.max(...longitudes);

  const padding = 0.01;
  const bbox = [
    minLng - padding,
    minLat - padding,
    maxLng + padding,
    maxLat + padding
  ].join(',');

  const centerLat = (minLat + maxLat) / 2;
  const centerLng = (minLng + maxLng) / 2;

  return `https://www.openstreetmap.org/export/embed.html?bbox=${encodeURIComponent(bbox)}&layer=mapnik&marker=${centerLat}%2C${centerLng}`;
}

export function PointsMapPage() {
  const [points, setPoints] = useState<CollectionPoint[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    api.collectionPoints()
      .then((data) => setPoints(data ?? []))
      .catch((err: unknown) => {
        setError(err instanceof Error ? err.message : 'Impossible de charger les points de collecte.');
      })
      .finally(() => setLoading(false));
  }, []);

  const activePoints = points.filter((point) => point.active);
  const embedUrl = mapUrl(points);

  return (
    <section className="citizen-page">
      <div className="citizen-page-heading">
        <span className="citizen-eyebrow">Carte EcoTrack</span>
        <h1>Points de collecte</h1>
        <p>Retrouvez les points de collecte disponibles et consultez leurs informations.</p>
      </div>

      {error && (
        <div className="citizen-alert citizen-alert-error" role="alert">
          {error}
        </div>
      )}

      {loading ? (
        <div className="citizen-card citizen-empty">
          Chargement des points de collecte...
        </div>
      ) : points.length === 0 ? (
        <div className="citizen-card citizen-empty">
          <h2>Aucun point de collecte disponible</h2>
          <p>Les points de collecte seront affichés lorsqu’ils seront publiés par le service.</p>
        </div>
      ) : (
        <>
          <div className="citizen-map-summary">
            <strong>{activePoints.length}</strong>
            <span>point(s) de collecte actif(s)</span>
          </div>

          {embedUrl && (
            <div className="citizen-card citizen-map-card">
              <iframe
                title="Carte OpenStreetMap des points de collecte"
                src={embedUrl}
                loading="lazy"
                className="citizen-map-frame"
              />
              <p className="citizen-map-credit">
                Carte © <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noreferrer">OpenStreetMap</a>.
                Les coordonnées de chaque point sont également accessibles dans la liste.
              </p>
            </div>
          )}

          <div className="citizen-point-grid">
            {points.map((point) => (
              <article className="citizen-card citizen-point-card" key={point.id}>
                <div className="citizen-detail-heading">
                  <h2>{point.name}</h2>
                  <span className={`citizen-point-state ${point.active ? 'is-active' : 'is-inactive'}`}>
                    {point.active ? 'Actif' : 'Inactif'}
                  </span>
                </div>

                {point.description && <p>{point.description}</p>}
                <p className="citizen-muted">{point.address || 'Adresse non renseignée'}</p>

                <div className="citizen-coordinates">
                  <span>Latitude : {point.latitude}</span>
                  <span>Longitude : {point.longitude}</span>
                </div>

                <div className="citizen-tags">
                  {(point.wasteTypes ?? []).map((type) => (
                    <span key={type}>{type}</span>
                  ))}
                </div>

                <a
                  className="citizen-text-link"
                  href={`https://www.openstreetmap.org/?mlat=${point.latitude}&mlon=${point.longitude}#map=17/${point.latitude}/${point.longitude}`}
                  target="_blank"
                  rel="noreferrer"
                >
                  Voir ce point sur OpenStreetMap →
                </a>
              </article>
            ))}
          </div>
        </>
      )}
    </section>
  );
}