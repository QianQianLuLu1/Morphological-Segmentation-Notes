// pronunciada/csrc/pronunciation-judge.cc
//
// Copyright (c)  2026  Moglearn

#include "pronunciada/csrc/pronunciation-judge.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <map>
#include <stdexcept>
#include <utility>

#include "onnxruntime_cxx_api.h"  // NOLINT
#include "pronunciada/csrc/pronunciation-math.h"

namespace pronunciada {

namespace {

constexpr int32_t kPitchDim = 14;  // 7 values at each of two 10 ms steps
constexpr double kRow = 0.02;      // seconds

float ClipF(float v, float lo, float hi) { return std::min(std::max(v, lo), hi); }

// [rows][14]: pitch, voicing and loudness at the two 10 ms steps of each row
std::vector<float> PitchRows(const PitchTrack &track, int32_t rows) {
  std::vector<float> f = PitchFrameFeatures(track);
  int32_t n = track.NumFrames();
  std::vector<float> reg = RegisterFeatures(f, n);
  std::vector<float> out(static_cast<size_t>(rows) * kPitchDim, 0.0f);
  if (n < 2) return out;
  for (int32_t t = 0; t != rows; ++t) {
    int32_t j = std::min(2 * t + 3, n - 2);
    float *o = &out[static_cast<size_t>(t) * kPitchDim];
    for (int32_t k = 0; k != 2; ++k) {
      for (int32_t c = 0; c != kNumPitchFeatures; ++c) {
        *o++ = ClipF(f[static_cast<size_t>(j + k) * kNumPitchFeatures + c], -5.08f, 5.08f);
      }
      for (int32_t c = 0; c != 2; ++c) {
        *o++ = ClipF(reg[static_cast<size_t>(j + k) * 2 + c], -5.08f, 5.08f);
      }
    }
  }
  return out;
}

}  // namespace

class Judge::Impl {
 public:
  Impl() : env_(ORT_LOGGING_LEVEL_ERROR, "pronunciada-judge") {}

  void Load(const Bundle &b, int32_t num_threads) {
    Ort::SessionOptions so;
    so.SetLogSeverityLevel(3);
    so.SetIntraOpNumThreads(num_threads > 0 ? std::min(num_threads, 2) : 2);
    so.SetInterOpNumThreads(1);
    size_t n = 0;
    const uint8_t *onnx = b.Bytes("judge/onnx", &n);
    sess_ = std::make_unique<Ort::Session>(env_, onnx, n, so);
    if (b.Has("judge/single_onnx")) {
      const uint8_t *single = b.Bytes("judge/single_onnx", &n);
      single_ = std::make_unique<Ort::Session>(env_, single, n, so);
    }
    layers_ = b.Lines("judge/layers");
    scales_ = b.Doubles("judge/scales");
    columns_ = b.Lines("judge/columns");
    if (layers_.size() != scales_.size()) {
      throw std::runtime_error("bundle entries 'judge/layers' and 'judge/scales' differ in length");
    }
    weight_ = b.Scalar("judge/weight");
    single_weight_ = single_ ? b.Scalar("judge/single_weight") : weight_;
    word_ = b.Scalar("judge/word_shift");
    one_word_ = b.Scalar("judge/one_word_shift");
    absent_ = b.Doubles("judge/absent");
    sound_ = b.Scalar("judge/sound_shift");
    if (b.Has("judge/tone_shift")) tone_ = b.Scalar("judge/tone_shift");
    sentence_line_ = b.Scalar("judge/sentence_line");
    if (b.Has("judge/grades")) {
      grade_weight_ = b.Scalar("judge/grade_weight");
      for (const std::string &k : b.Lines("judge/grades")) {
        grades_[k] = b.Doubles("judge/grade/" + k);
      }
    }
    for (const char *k : {"word", "sound"}) {
      std::string name = std::string("judge/part_grade/") + k;
      if (b.Has(name)) part_grades_[k] = b.Doubles(name);
    }
    if (b.Has("judge/full_weight")) full_weight_ = b.Scalar("judge/full_weight");
  }

  bool Run(const float *lp, int32_t T, int32_t V, const Target &target,
           const std::vector<Slot> &slots, const FeatureContext &ctx,
           const PitchTrack &track, const AcousticOutput &ac, double dur,
           Result *r) const {
    int64_t n = static_cast<int64_t>(target.sounds.size());
    int64_t nw = static_cast<int64_t>(target.words.size());
    if (n == 0 || T < 2) return false;
    std::vector<const std::vector<float> *> L;
    std::vector<int32_t> D;
    int64_t dim = 0;
    for (const std::string &name : layers_) {
      auto it = ac.layers.find(name);
      if (it == ac.layers.end()) return false;
      L.push_back(&it->second);
      D.push_back(ac.layer_dim.at(name));
      dim += D.back();
    }
    // the alignment on the model's own output, before the language adapter
    Evidence ev = ScoreSlots(lp, T, V, slots, *ctx.tokens);
    Table tab = PhoneTable(lp, T, V, target, ev, ctx, dur);

    std::vector<float> enc(static_cast<size_t>(T) * dim);
    float *o = enc.data();
    for (int32_t t = 0; t != T; ++t) {
      for (size_t l = 0; l != L.size(); ++l) {
        const float *x = L[l]->data() + static_cast<size_t>(t) * D[l];
        float s = static_cast<float>(scales_[l]);
        for (int32_t c = 0; c != D[l]; ++c) *o++ = ClipF(x[c] / s, -3.97f, 3.97f);
      }
    }
    std::vector<float> post(static_cast<size_t>(T) * V);
    for (size_t i = 0; i != post.size(); ++i) {
      post[i] = 1.5f + std::max(lp[i], -21.25f) / 3.0f;
    }
    std::vector<float> pitch = PitchRows(track, T);

    // where each sound sits, and its neighbours
    std::vector<int32_t> a(n), e(n);
    for (int64_t i = 0; i != n; ++i) {
      a[i] = ev.slots[i].start_frame;
      e[i] = ev.slots[i].end_frame;
    }
    std::vector<double> before(n), after(n), first(n, 0.0), last(n, 0.0);
    double gaps = 0.0;
    for (int64_t i = 0; i != n; ++i) {
      before[i] = a[i] - (i ? e[i - 1] : 0);
      after[i] = (i + 1 < n ? a[i + 1] : T) - e[i];
      if (i) gaps += std::max(0, a[i] - e[i - 1]);
    }
    std::vector<float> words(static_cast<size_t>(nw) * n, 0.0f);
    for (int64_t k = 0; k != nw; ++k) {
      const TargetWord &w = target.words[k];
      first[w.first_sound] = 1.0;
      last[w.end_sound - 1] = 1.0;
      for (int32_t i = w.first_sound; i != w.end_sound; ++i) words[k * n + i] = 1.0f;
    }
    int64_t nc = static_cast<int64_t>(columns_.size());
    std::vector<float> evidence(static_cast<size_t>(n) * 2 * nc, 0.0f);
    for (int64_t c = 0; c != nc; ++c) {
      const std::string &name = columns_[c];
      const std::vector<double> *v = name == "gap_before"   ? &before
                                     : name == "gap_after"  ? &after
                                     : name == "word_start" ? &first
                                     : name == "word_end"   ? &last
                                                            : tab.Num(name);
      for (int64_t i = 0; i != n; ++i) {
        float x = v ? static_cast<float>((*v)[i]) : static_cast<float>(kNaN);
        float *row = &evidence[static_cast<size_t>(i) * 2 * nc];
        if (x != x) {
          row[nc + c] = 1.0f;
        } else if (std::isfinite(x)) {
          float g = std::log1p(std::fabs(x));
          row[c] = x > 0 ? g : x < 0 ? -g : 0.0f;
        }
      }
    }
    std::vector<float> symbols(static_cast<size_t>(n) * V, 0.0f);
    std::vector<int64_t> asked(static_cast<size_t>(n) * 4), start(n), end(n);
    for (int64_t i = 0; i != n; ++i) {
      const TargetSound &p = target.sounds[i];
      const TargetSyllable &q = target.syllables[p.syllable];
      for (int32_t id : slots[i].alts[0].ids) symbols[static_cast<size_t>(i) * V + id] = 1.0f;
      asked[i * 4] = q.tone;
      asked[i * 4 + 1] = q.stress < 0 ? 3 : q.stress;
      asked[i * 4 + 2] = p.length == "long" ? 2 : p.length == "short" ? 1 : 0;
      asked[i * 4 + 3] = p.nucleus ? 1 : 0;
      start[i] = std::max(0, std::min(a[i], T - 1));
      end[i] = std::max<int64_t>(std::min(e[i], T), start[i] + 1);
    }
    std::array<float, 5> clip = {
        static_cast<float>(std::log(dur)), static_cast<float>(n / dur),
        static_cast<float>(std::log(static_cast<double>(n))),
        static_cast<float>(a[0] * kRow), static_cast<float>(gaps * kRow / dur)};

    auto mem = Ort::MemoryInfo::CreateCpu(OrtDeviceAllocator, OrtMemTypeDefault);
    std::vector<Ort::Value> in;
    std::vector<const char *> names;
    auto addf = [&](const char *name, float *d, size_t size, std::vector<int64_t> shape) {
      names.push_back(name);
      in.push_back(Ort::Value::CreateTensor<float>(mem, d, size, shape.data(), shape.size()));
    };
    auto addi = [&](const char *name, std::vector<int64_t> *d, std::vector<int64_t> shape) {
      names.push_back(name);
      in.push_back(Ort::Value::CreateTensor<int64_t>(mem, d->data(), d->size(), shape.data(),
                                                     shape.size()));
    };
    addf("enc", enc.data(), enc.size(), {T, dim});
    addf("lp", post.data(), post.size(), {T, V});
    addf("pitch", pitch.data(), pitch.size(), {T, kPitchDim});
    addf("evidence", evidence.data(), evidence.size(), {n, 2 * nc});
    addf("symbols", symbols.data(), symbols.size(), {n, V});
    addi("asked", &asked, {n, 4});
    addi("start", &start, {n});
    addi("end", &end, {n});
    addf("words", words.data(), words.size(), {nw, n});
    addf("clip", clip.data(), clip.size(), {5});
    const char *outs[] = {"sound", "word", "sentence"};
    Ort::Session *net = nw == 1 && single_ ? single_.get() : sess_.get();
    auto res = net->Run(Ort::RunOptions{nullptr}, names.data(), in.data(), in.size(), outs, 3);
    const float *s = res[0].GetTensorData<float>();
    const float *w = res[1].GetTensorData<float>();
    const float *g = res[2].GetTensorData<float>();
    r->sound.resize(n);
    r->tone.resize(n);
    r->word.resize(nw);
    for (int64_t i = 0; i != n; ++i) {
      r->sound[i] = -static_cast<double>(s[i * 5 + 3]);
      r->tone[i] = -static_cast<double>(s[i * 5 + 4]);
    }
    for (int64_t k = 0; k != nw; ++k) r->word[k] = -static_cast<double>(w[k * 2 + 1]);
    r->sentence.assign(g, g + res[2].GetTensorTypeAndShapeInfo().GetElementCount());
    return true;
  }

  Ort::Env env_;
  std::unique_ptr<Ort::Session> sess_;
  std::unique_ptr<Ort::Session> single_;  // reads prompts of one word; may be missing
  std::vector<std::string> layers_, columns_;
  std::vector<double> scales_, absent_;
  double weight_ = 0.5, single_weight_ = 0.5, grade_weight_ = 0.5, sentence_line_ = 0.0;
  double word_ = 0.0, one_word_ = 0.0, sound_ = 0.0, tone_ = 0.0;
  // kind -> index in the output, mean and spread of the released grade, mean
  // and spread of the network's
  std::map<std::string, std::vector<double>> grades_;
  // kind -> factor and offset of the network's probability, and what is taken
  // off its log-odds first
  std::map<std::string, std::vector<double>> part_grades_;
  double full_weight_ = 0.0;
};

Judge::Judge() : impl_(std::make_unique<Impl>()) {}

Judge::~Judge() = default;

std::unique_ptr<Judge> Judge::Create(const Bundle &bundle, int32_t num_threads,
                                     std::string *error) {
  if (!bundle.Has("judge/onnx")) return nullptr;
  auto j = std::unique_ptr<Judge>(new Judge);
  try {
    j->impl_->Load(bundle, num_threads);
  } catch (const Ort::Exception &e) {
    if (error) *error = std::string("cannot load the second scoring network: ") + e.what();
    return nullptr;
  }
  return j;
}

const std::vector<std::string> &Judge::LayerOutputs() const { return impl_->layers_; }

bool Judge::Run(const float *lp, int32_t T, int32_t V, const Target &target,
                const std::vector<Slot> &slots, const FeatureContext &ctx,
                const PitchTrack &track, const AcousticOutput &acoustic,
                double dur, Result *result) const {
  return impl_->Run(lp, T, V, target, slots, ctx, track, acoustic, dur, result);
}

double Judge::SoundShift() const { return impl_->sound_; }

double Judge::ToneShift() const { return impl_->tone_; }

double Judge::WordShift(int32_t num_words) const {
  return num_words == 1 ? impl_->one_word_ : impl_->word_;
}

double Judge::Said(double prob, double present) const {
  double p = Clip(prob, 1e-6, 1 - 1e-6), q = Clip(present, 1e-6, 1 - 1e-6);
  double z = std::log(p / (1 - p)) +
             impl_->absent_.at(0) * std::min(std::log(q / (1 - q)) - impl_->absent_.at(1), 0.0);
  return 1.0 / (1.0 + std::exp(-z));
}

double Judge::Mix(double prob, double judged, double shift) const {
  return MixAt(impl_->weight_, prob, judged, shift);
}

double Judge::MixWord(double prob, double judged, double shift, int32_t num_words) const {
  return MixAt(num_words == 1 ? impl_->single_weight_ : impl_->weight_, prob, judged, shift);
}

double Judge::MixAt(double w, double prob, double judged, double shift) {
  double p = Clip(prob, 1e-5, 1 - 1e-5);
  double j = Clip(judged, -11.5, 11.5) + shift;
  return 1.0 / (1.0 + std::exp(-((1 - w) * std::log(p / (1 - p)) + w * j)));
}

double Judge::Grade(const std::string &kind, double released, const Result &r) const {
  auto it = impl_->grades_.find(kind);
  if (it == impl_->grades_.end()) return released;
  const std::vector<double> &g = it->second;
  double w = impl_->grade_weight_;
  double j = r.sentence.at(static_cast<size_t>(g[0]));
  return Clip((1 - w) * released + w * (g[1] + g[2] * (j - g[3]) / g[4]), 0.0, 1.0);
}

bool Judge::HasPartGrades() const { return !impl_->part_grades_.empty(); }

double Judge::FullWeight() const { return impl_->full_weight_; }

double Judge::PartGrade(const std::string &kind, double released, double judged) const {
  auto it = impl_->part_grades_.find(kind);
  if (it == impl_->part_grades_.end()) return released;
  double w = impl_->grade_weight_;
  double p = 1.0 / (1.0 + std::exp(-Clip(judged - it->second[2], -30.0, 30.0)));
  return Clip((1 - w) * released + w * (it->second[0] * p + it->second[1]), 0.0, 1.0);
}

double Judge::Sentence(double prob, double sound) const {
  double z = -impl_->sentence_line_;
  for (double p : {prob, sound}) {
    p = std::min(std::max(p, 1e-4), 1 - 1e-4);
    z += std::log(p / (1 - p));
  }
  return std::min(std::max(1.0 / (1.0 + std::exp(-z)), 1e-4), 1 - 1e-4);
}

double Judge::Character(double tone, const double *sounds, int32_t n) {
  auto sig = [](double z) { return 1.0 / (1.0 + std::exp(-std::min(std::max(z, -30.0), 30.0))); };
  double p = sig(tone);
  if (n > 0) p *= sig(*std::min_element(sounds, sounds + n));
  p = std::min(std::max(p, 1e-5), 1 - 1e-5);
  return std::log(p / (1 - p));
}

}  // namespace pronunciada
