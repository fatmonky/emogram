(ns emogram.gram.regions
  "Highlighted areas in the Overlay: where many curves pass close together.")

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

(defn pins-near
  "The notes worth showing for an area: near it in time and in height."
  [{:keys [u0 u1 v-lo v-hi]} pins]
  (filterv (fn [{:keys [u v]}]
             (and (>= u (- u0 0.05)) (<= u (+ u1 0.05)) (>= v (- v-lo 0.2)) (<= v (+ v-hi 0.2))))
           pins))
