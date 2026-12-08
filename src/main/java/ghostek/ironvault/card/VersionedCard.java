package ghostek.ironvault.card;

// A card with its version, for the ETag. The version stays out of the response, whose JSON the web app reads.
// T is the response of the version asked for: CardResponse in 1.0, CardV2Response in 2.0. Each API version gets
// its own ETag built from this same number ("3" in 1.0, "3-v2" in 2.0), so one version's ETag never matches the other
public record VersionedCard<T>(T card, Long version) {
}
