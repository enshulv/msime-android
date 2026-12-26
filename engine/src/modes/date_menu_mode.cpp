#include "learning/local_order.h"
#include "modes/mode.h"

#include "msime/date_formats.h"

namespace msime {

namespace {

class DateMenuMode : public Mode {
  public:
    std::optional<SpaceAction> space(const ModeContext &, const CompositionView &composition,
                                     const std::vector<Candidate> &candidates) const override {
        if (!date_category_labelled(composition.listing) || candidates.empty()) return std::nullopt;
        return SpaceAction::SelectFirst;
    }

    bool query(const Query &query, std::vector<Candidate> &out) const override {
        const auto category = date_category_labelled(query.composition.listing);
        if (!category) return false;
        const int length = static_cast<int>(query.composition.keys.size());
        double score = 100.0;
        std::vector<DateFormat> formats = date_time_formats(*category, query.now, query.resources.lunar());
        const char *name = date_category_key(*category);
        learning::arrange_dates(query.resources.user, name, formats);
        learning::fix_dates(query.resources.user, name, formats);
        for (auto &format : formats) {
            Candidate row;
            row.text = std::move(format.text);
            row.key = learning::date_key(name, format.id);
            row.source = Source::DateTime;
            row.annotation = date_category_label(*category);
            row.score = score;
            row.consumed_raw = length;
            out.push_back(std::move(row));
            score -= 0.001;
        }
        return true;
    }
};

} // namespace

std::unique_ptr<Mode> make_date_menu_mode() {
    return std::make_unique<DateMenuMode>();
}

} // namespace msime
