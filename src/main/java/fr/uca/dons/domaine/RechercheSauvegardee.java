package fr.uca.dons.domaine;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class RechercheSauvegardee {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    private Utilisateur utilisateur;

    @Column(nullable = false)
    private String nom;

    private String texte;

    private String zoneGeographique;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32)
    private EtatObjet etatObjet;

    @ElementCollection
    @CollectionTable(name = "recherche_sauvegardee_mot_cle", joinColumns = @JoinColumn(name = "recherche_id"))
    @OrderColumn(name = "rang")
    @Column(name = "mot_cle", nullable = false)
    private List<String> motsCles = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32)
    private StatutAnnonce statut;

    private Boolean mainPropre;

    private Boolean envoiPossible;

    @Column(nullable = false)
    private boolean notificationsActives;

    @Column(nullable = false)
    private Instant dateCreation;

    @Version
    @Column(nullable = false)
    private Long version;

    public Long getId() {
        return id;
    }

    public Utilisateur getUtilisateur() {
        return utilisateur;
    }

    public void setUtilisateur(Utilisateur utilisateur) {
        this.utilisateur = utilisateur;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public String getTexte() {
        return texte;
    }

    public void setTexte(String texte) {
        this.texte = texte;
    }

    public String getZoneGeographique() {
        return zoneGeographique;
    }

    public void setZoneGeographique(String zoneGeographique) {
        this.zoneGeographique = zoneGeographique;
    }

    public EtatObjet getEtatObjet() {
        return etatObjet;
    }

    public void setEtatObjet(EtatObjet etatObjet) {
        this.etatObjet = etatObjet;
    }

    /** Premier mot-clé (compatibilité avec le champ unique d’origine). */
    public String getMotCle() {
        return motsCles.isEmpty() ? null : motsCles.getFirst();
    }

    public void setMotCle(String motCle) {
        setMotsCles(motCle == null ? List.of() : List.of(motCle));
    }

    public List<String> getMotsCles() {
        return motsCles;
    }

    public void setMotsCles(List<String> motsCles) {
        this.motsCles.clear();
        this.motsCles.addAll(motsCles);
    }

    public StatutAnnonce getStatut() {
        return statut;
    }

    public void setStatut(StatutAnnonce statut) {
        this.statut = statut;
    }

    public Boolean getMainPropre() {
        return mainPropre;
    }

    public void setMainPropre(Boolean mainPropre) {
        this.mainPropre = mainPropre;
    }

    public Boolean getEnvoiPossible() {
        return envoiPossible;
    }

    public void setEnvoiPossible(Boolean envoiPossible) {
        this.envoiPossible = envoiPossible;
    }

    public boolean isNotificationsActives() {
        return notificationsActives;
    }

    public void setNotificationsActives(boolean notificationsActives) {
        this.notificationsActives = notificationsActives;
    }

    public Instant getDateCreation() {
        return dateCreation;
    }

    public void setDateCreation(Instant dateCreation) {
        this.dateCreation = dateCreation;
    }

    public Long getVersion() {
        return version;
    }
}
