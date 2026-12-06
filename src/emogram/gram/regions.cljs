(ns emogram.gram.regions
  "Highlighted areas in the Overlay: where many curves pass close together, the few places
  where people's feelings are furthest apart, and bands over everyone's highest and lowest moments.")

(defn band
  "High (above +0.25) 1, neutral 0, or low (below -0.25) -1. A highlighted area never crosses bands."
  [v]
  (cond (> v 0.25) 1 (< v -0.25) -1 :else 0))

(def band-name {1 "A high point" 0 "Around neutral" -1 "A low point"})

(def grid {:cols 48 :rows 24})

;; Ordered, for the menu.
(def closeness-options [["very close" 0.09] ["close" 0.15] ["roughly together" 0.25]])
(def closeness (into {} closeness-options))

(defn- row-centre [rows r] (- 1 (/ (* (+ r 0.5) 2) rows)))

(defn compute-regions
  "Splits the chart into a grid. A cell is hot when at least `threshold` curves pass within
  `closeness` (on the -1..1 scale) of its centre. Neighbouring hot cells in the same band
  join into one area. `curves` is a seq of {:id :curve}. Each area is
  {:cells [[col row] ...] :ids #{...} :band :u0 :u1 :v-lo :v-hi}."
  [curves {:keys [threshold closeness cols rows] :or {cols (:cols grid) rows (:rows grid)}}]
  (let [vc (partial row-centre rows)
        cells (reduce
               (fn [acc {:keys [id curve]}]
                 (let [{:keys [u0 u1 f]} curve]
                   (reduce
                    (fn [acc j]
                      (let [a (max (/ j cols) u0)
                            b (min (/ (inc j) cols) u1)]
                        (if (> a b)
                          acc
                          (let [ys [(f a) (f (/ (+ a b) 2)) (f b)]
                                lo (- (apply min ys) closeness)
                                hi (+ (apply max ys) closeness)]
                            (reduce (fn [acc r]
                                      (if (<= lo (vc r) hi) (update acc [j r] (fnil conj #{}) id) acc))
                                    acc (range rows))))))
                    acc (range cols))))
               {} curves)
        hot? (fn [[j r]] (and (< -1 j cols) (< -1 r rows) (>= (count (get cells [j r])) threshold)))]
    (loop [todo (for [j (range cols) r (range rows)] [j r])
           seen #{}
           regions []]
      (if-let [[start & more] (seq todo)]
        (if (or (seen start) (not (hot? start)))
          (recur more seen regions)
          (let [bd (band (vc (second start)))
                [found seen] (loop [stack [start] seen (conj seen start) found []]
                               (if-let [[cj cr :as c] (peek stack)]
                                 (let [nbrs (for [n [[(inc cj) cr] [(dec cj) cr] [cj (inc cr)] [cj (dec cr)]]
                                                  :when (and (hot? n) (not (seen n)) (= bd (band (vc (second n)))))]
                                              n)]
                                   (recur (into (pop stack) nbrs) (into seen nbrs) (conj found c)))
                                 [found seen]))
                js (map first found)
                vs (map (comp vc second) found)]
            (recur more seen
                   (conj regions {:cells found
                                  :ids (into #{} (mapcat #(get cells %)) found)
                                  :band bd
                                  :u0 (/ (apply min js) cols)
                                  :u1 (/ (inc (apply max js)) cols)
                                  :v-lo (- (apply min vs) (/ 1 rows))
                                  :v-hi (+ (apply max vs) (/ 1 rows))}))))
        regions))))

(def most-apart
  "How many places the Overlay stripes: the ones where feelings are furthest apart."
  3)

(def min-gap
  "The smallest gap between highest and lowest feeling worth striping: below it, people feel alike."
  0.25)

(def ^:private near-peak
  "A striped place runs on either side of its widest point while the gap stays this close to it."
  0.1)

(defn compute-furthest
  "The `top` places where the highest and lowest curves are furthest apart, returned in
  time order. At every grid column with at least two curves, the gap is the distance between
  the highest and lowest. The widest gaps of at least `min-gap` that are peaks (no wider than their neighbours) each
  start a place, which runs on either side while the gap stays within `near-peak` of it.
  Each covers, column by column, the span from the lowest curve to the highest:
  {:kind :apart :cells :ids :levels :gap :u0 :u1 :v-lo :v-hi}. :levels is each person's
  average feeling there, and :gap the widest distance between highest and lowest."
  [curves {:keys [top cols rows] :or {top most-apart cols (:cols grid) rows (:rows grid)}}]
  (let [vc (partial row-centre rows)
        half-row (/ 1 rows)
        columns (vec (for [j (range cols)
                           :let [u (/ (+ j 0.5) cols)
                                 here (for [{:keys [id curve]} curves
                                            :let [{:keys [u0 u1 f]} curve]
                                            :when (<= u0 u u1)]
                                        [id (f u)])
                                 vs (map second here)]]
                       (when (>= (count here) 2)
                         (let [lo (apply min vs) hi (apply max vs)]
                           {:j j :here here :lo lo :hi hi :gap (- hi lo)}))))
        gap-at #(get-in columns [% :gap] -1)
        peak? (fn [j] (and (>= (gap-at j) min-gap) (>= (gap-at j) (gap-at (dec j))) (>= (gap-at j) (gap-at (inc j)))))
        grow (fn [taken j]
               (let [floor (- (gap-at j) near-peak)
                     ok? #(and (not (taken %)) (>= (gap-at %) floor))
                     lo (loop [k j] (if (ok? (dec k)) (recur (dec k)) k))
                     hi (loop [k j] (if (ok? (inc k)) (recur (inc k)) k))]
                 (range lo (inc hi))))
        runs (loop [[j & more] (sort-by #(- (gap-at %)) (filter peak? (range cols))) taken #{} runs []]
               (cond
                 (or (nil? j) (= top (count runs))) runs
                 ;; A peak inside or right beside a place already striped belongs to it.
                 (some taken [(dec j) j (inc j)]) (recur more taken runs)
                 :else (let [run (grow taken j)]
                         (recur more (into taken run) (conj runs (mapv columns run))))))
        area (fn [run]
               (let [by-id (reduce (fn [m [id v]] (update m id (fnil conj []) v)) {} (mapcat :here run))]
                 {:kind :apart
                  :cells (vec (for [{:keys [j lo hi]} run
                                    r (range rows)
                                    :when (<= (- lo half-row) (vc r) (+ hi half-row))]
                                [j r]))
                  :ids (set (keys by-id))
                  :levels (into {} (for [[id vs] by-id] [id (/ (reduce + vs) (count vs))]))
                  :gap (apply max (map :gap run))
                  :u0 (/ (:j (first run)) cols)
                  :u1 (/ (inc (:j (last run))) cols)
                  :v-lo (apply min (map :lo run))
                  :v-hi (apply max (map :hi run))}))]
    (->> runs (map area) (sort-by :u0) vec)))

(def ranked-kinds
  "Areas whose people are listed by how they felt there, each with their level."
  #{:apart :peaks :troughs})

(defn compute-extremes
  "A band across the whole chart over everyone's highest moment, and one over everyone's
  lowest. Each person's highest moment is their highest pin (the curve never overshoots a
  pin), and lowest their lowest. A band runs from the lowest of those highs to the highest
  (troughs: the other way), a row wider each side. `people` is a seq of {:id :pins}; people
  without pins are left out. Returns [peaks troughs], each
  {:kind :cells :ids :levels :pins :u0 :u1 :v-lo :v-hi}, where :levels is each person's
  level there and :pins the id of the pin at it; or [] with nobody to show."
  [people {:keys [cols rows] :or {cols (:cols grid) rows (:rows grid)}}]
  (let [people (filter (comp seq :pins) people)
        vc (partial row-centre rows)
        pad (/ 1 rows)
        band (fn [kind pick]
               (let [at (into {} (for [{:keys [id pins]} people] [id (apply pick :v pins)]))
                     vs (map :v (vals at))
                     v-lo (max -1 (- (apply min vs) pad))
                     v-hi (min 1 (+ (apply max vs) pad))]
                 {:kind kind
                  :cells (vec (for [r (range rows) :when (<= v-lo (vc r) v-hi) j (range cols)] [j r]))
                  :ids (set (keys at))
                  :levels (update-vals at :v)
                  :pins (update-vals at :id)
                  :u0 0 :u1 1 :v-lo v-lo :v-hi v-hi}))]
    (if (seq people)
      [(band :peaks max-key) (band :troughs min-key)]
      [])))

(defn report-order
  "The areas in the order an export numbers and lists them: everyone's highest, then lowest
  points, then where feelings are furthest apart, then where people feel alike. Keeps each
  kind's own order."
  [areas]
  (vec (sort-by #(case (:kind %) :peaks 0 :troughs 1 :apart 2 3) areas)))

(defn gap-text
  "How far apart a striped place's highest and lowest feelings get, like \"1.55 apart, out of 2\"."
  [{:keys [gap]}]
  (str (.toFixed gap 2) " apart, out of 2"))

(defn area-title
  "A highlighted area's heading, like \"A low point: 3 of 4 people\" or \"Furthest apart: 2 of 4 people\"."
  [{:keys [kind band]} n total]
  (str (case kind :apart "Furthest apart" :peaks "Highest points" :troughs "Lowest points" (band-name band))
       ": " n " of " total " people"))

(defn pins-near
  "The notes worth showing for an area, from the person `id`'s `pins`: the pin at their high or
  low for a band; otherwise those near it in time and, for a close-together area, in height."
  [{:keys [kind u0 u1 v-lo v-hi pins] :as _area} id person-pins]
  (if (#{:peaks :troughs} kind)
    (filterv #(= (:id %) (get pins id)) person-pins)
    (filterv (fn [{:keys [u v]}]
               (and (>= u (- u0 0.05)) (<= u (+ u1 0.05))
                    (or (= kind :apart) (and (>= v (- v-lo 0.2)) (<= v (+ v-hi 0.2))))))
             person-pins)))
