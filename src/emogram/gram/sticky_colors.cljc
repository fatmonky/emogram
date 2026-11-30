(ns emogram.gram.sticky-colors
  "Paper colours a Researcher can give individual Stickies, e.g. to code themes across Grams.
  The colours belong to the Researcher's reading of a Gram: they are stored apart from the
  Interviewee's Stickies (grams.sticky_colors), and Interviewees always see yellow.
  Each is light enough for dark text, and distinct from the yellow Overlay highlight.
  A colour map is {sticky-id-string colour-string}; Stickies not listed are yellow.")

;; Ordered, for the picker.
(def colors
  [["yellow" {:label "Yellow" :paper "#ffe98a" :edge "#e8cf5c" :ink "#3a3000"}]
   ["pink" {:label "Pink" :paper "#ffc9dc" :edge "#e89ab6" :ink "#4a1026"}]
   ["blue" {:label "Blue" :paper "#c7e3ff" :edge "#8fbbe8" :ink "#0d2a4a"}]
   ["green" {:label "Green" :paper "#ccf0c2" :edge "#94cf86" :ink "#173d12"}]
   ["orange" {:label "Orange" :paper "#ffd6a8" :edge "#eba866" :ink "#4a2400"}]
   ["lilac" {:label "Lilac" :paper "#e2d4ff" :edge "#b49de8" :ink "#2c1a52"}]])

(def ^:private by-key (into {} colors))
(def default-color "yellow")

(defn color? [x] (and (string? x) (contains? by-key x)))

(defn palette
  "The paper colours for a key, falling back to yellow for anything unknown."
  [k]
  (by-key (if (color? k) k default-color)))

(defn css-vars
  "Style map that recolours the Sticky (or anything paper-coloured) it's set on."
  [k]
  (let [{:keys [paper edge ink]} (palette k)]
    {"--paper" paper "--paper-edge" edge "--paper-ink" ink}))

(defn with-color
  "The map with one Sticky's colour set; yellow is stored as no entry."
  [m id color]
  (if (= color default-color) (dissoc m id) (assoc m id color)))
