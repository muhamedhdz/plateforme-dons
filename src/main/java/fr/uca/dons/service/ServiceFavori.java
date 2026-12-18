package fr.uca.dons.service;

import fr.uca.dons.depot.AnnonceRepository;
import fr.uca.dons.depot.FavoriRepository;
import fr.uca.dons.depot.UtilisateurRepository;
import fr.uca.dons.domaine.Favori;
import fr.uca.dons.domaine.FavoriId;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ServiceFavori {
    private final FavoriRepository favoris;
    private final AnnonceRepository annonces;
    private final UtilisateurRepository utilisateurs;
    private final EntityManager entites;
    private final Clock horloge;

    public ServiceFavori(FavoriRepository favoris, AnnonceRepository annonces, UtilisateurRepository utilisateurs,
                         EntityManager entites, Clock horloge) {
        this.favoris = favoris;
        this.annonces = annonces;
        this.utilisateurs = utilisateurs;
        this.entites = entites;
        this.horloge = horloge;
    }

    @Transactional(readOnly = true)
    public List<AnnonceVue> lister(Long utilisateurId) {
        return favoris.findByUtilisateurIdOrderByDateAjoutDescAnnonceIdAsc(utilisateurId).stream()
                .map(f -> AnnonceVue.depuis(f.getAnnonce())).toList();
    }

    @Transactional(readOnly = true)
    public boolean estFavori(Long utilisateurId, Long annonceId) {
        return favoris.existsById(new FavoriId(utilisateurId, annonceId));
    }

    public void ajouter(Long utilisateurId, Long annonceId) {
        var annonce = annonces.findPourModificationById(annonceId)
                .orElseThrow(() -> new RessourceIntrouvableException("Annonce introuvable."));
        if (!favoris.existsById(new FavoriId(utilisateurId, annonceId))) {
            var favori = new Favori();
            favori.setAnnonce(annonce);
            favori.setUtilisateur(utilisateurs.getReferenceById(utilisateurId));
            favori.setDateAjout(horloge.instant());
            entites.persist(favori);
            utilisateurs.personnalisationModifiee(utilisateurId, favori.getDateAjout());
        }
    }

    public void retirer(Long utilisateurId, Long annonceId) {
        var id = new FavoriId(utilisateurId, annonceId);
        if (annonces.findPourModificationById(annonceId).isPresent() && favoris.existsById(id)) {
            favoris.deleteById(id);
            utilisateurs.personnalisationModifiee(utilisateurId, horloge.instant());
        }
    }
}
