(ns emogram.gram.doc
  "What a Gram holds, and checking what the editor autosaves.

  A Sticky is {:id :u :v :text :w :h :ox :oy :hidden :z}. The pin (u, v) is the data;
  the note's box is placed relative to the pin in chart units (see geometry), so the note
  can sit away from its pin, and a line joins them.")

(def max-stickies 150)

(defn- finite? [x] #?(:clj (Double/isFinite (double x)) :cljs (js/isFinite x)))
(defn- num-in? [x lo hi] (and (number? x) (finite? x) (<= lo x hi)))
(defn- str-max? [x n] (and (string? x) (<= (count x) n)))

(def ^:private sticky-checks
  {:id #(and (string? %) (<= 1 (count %) 40))
   :u #(num-in? % 0 1)
   :v #(num-in? % -1 1)
   :text #(str-max? % 4000)
   :w #(num-in? % 30 1200)
   :h #(num-in? % 24 800)
   :ox #(num-in? % -1400 1400)
   :oy #(num-in? % -900 900)
   :hidden boolean?
   :z #(and (integer? %) (>= % 0))})

(defn parse-sticky
  "The Sticky with only its known fields, or nil if any is missing or out of range."
  [s]
  (when (map? s)
    (let [clean (select-keys s (keys sticky-checks))]
      (when (every? (fn [[k ok?]] (ok? (get clean k))) sticky-checks)
        clean))))

(defn parse-doc
  "What the editor autosaves: {:start-label :stickies :curve-on :pins-only}.
  Returns the checked doc, or nil."
  [{:keys [start-label stickies curve-on pins-only]}]
  (when (and (str-max? start-label 200)
             (sequential? stickies)
             (<= (count stickies) max-stickies)
             (boolean? curve-on)
             (boolean? pins-only))
    (let [parsed (mapv parse-sticky stickies)]
      (when (every? some? parsed)
        {:start-label start-label :stickies parsed :curve-on curve-on :pins-only pins-only}))))
