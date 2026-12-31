// pronunciada/csrc/pronunciation-judge.h
//
// Copyright (c)  2026  Moglearn

#ifndef PRONUNCIADA_CSRC_PRONUNCIATION_JUDGE_H_
#define PRONUNCIADA_CSRC_PRONUNCIATION_JUDGE_H_

#include <memory>
#include <string>
#include <unordered_map>
#include <vector>

#include "pronunciada/csrc/pronunciation-acoustic-model.h"
#include "pronunciada/csrc/pronunciation-aligner.h"
#include "pronunciada/csrc/pronunciation-bundle.h"
#include "pronunciada/csrc/pronunciation-features.h"
#include "pronunciada/csrc/pronunciation-pitch.h"
#include "pronunciada/csrc/pronunciation-target.h"

namespace pronunciada {

// The second scoring network (pronunciada/judge.py). It reads the speech
// model's 20 ms rows around every expected sound (three inner layers, the
// sound probabilities before the language adapter, pitch and loudness) next
// to the alignment evidence. Its answers are averaged with the calibrators'
// in log-odds.
class Judge {
 public:
  struct Result {
    // log-odds that it was said right
    std::vector<double> word;   // per word
    std::vector<double> sound;  // per sound
    std::vector<double> tone;   // per sound: the tone carried by a vowel
    std::vector<double> sentence;  // grades on the network's own scales
  };

  // nullptr without an error when the bundle has no such network.
  static std::unique_ptr<Judge> Create(const Bundle &bundle,
                                       int32_t num_threads, std::string *error);
  ~Judge();

  // Outputs of the speech model the network reads.
  const std::vector<std::string> &LayerOutputs() const;

  // lp: [T][V] log-posteriors before the adapter; ctx: as for the scorer's
  // own feature table. False when there is nothing to judge.
  bool Run(const float *lp, int32_t T, int32_t V, const Target &target,
           const std::vector<Slot> &slots, const FeatureContext &ctx,
           const PitchTrack &track, const AcousticOutput &acoustic, double dur,
           Result *result) const;

  // What is taken off the log-odds of a sound, of a tone, and of a word.
  double SoundShift() const;
  double ToneShift() const;
  double WordShift(int32_t num_words) const;

  // The probability of a word that may not have been said at all.
  double Said(double prob, double present) const;

  // The two answers averaged in log-odds; shift: how far the judge's moves
  // with the strictness.
  double Mix(double prob, double judged, double shift = 0.0) const;

  // The same for a word: a prompt of one word has a network and a weight of
  // its own in some languages.
  double MixWord(double prob, double judged, double shift, int32_t num_words) const;

  // The 0-1 sentence grade of `kind` ("accuracy", ...) averaged with the
  // network's; unchanged for a language or kind it was not taught.
  double Grade(const std::string &kind, double released,
               const Result &result) const;

  // The 0-1 grade of a `kind` ("word" or "sound") of a sentence averaged with
  // the network's; unchanged for a language it was not taught.
  double PartGrade(const std::string &kind, double released,
                   double judged) const;
  bool HasPartGrades() const;
  // how much of a sound's grade comes from the sound model's own answer to
  // "would the experts give this the full 2"; 0 without such an answer
  double FullWeight() const;

  // Log-odds that a Mandarin character was right: its tone and its sounds.
  static double Character(double tone, const double *sounds, int32_t n);

  // Probability of a sentence of two or more words from the sentence heads'
  // and the average sound's (judge.py sentence).
  double Sentence(double prob, double sound) const;

 private:
  Judge();
  static double MixAt(double w, double prob, double judged, double shift);
  class Impl;
  std::unique_ptr<Impl> impl_;
};

}  // namespace pronunciada

#endif  // PRONUNCIADA_CSRC_PRONUNCIATION_JUDGE_H_
