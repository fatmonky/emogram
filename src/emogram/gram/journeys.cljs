(ns emogram.gram.journeys
  "Journeys: plain maths on the shape of each person's curve, no reading of the words.
  Shape measures (when and how low the lowest point was, how far they recovered, how many
  dips) and groups of people whose curves look alike. Every Gram runs from that person's own
  start (u 0) to now (u 1), so shapes compare across people even when their periods differ.")

(def swing
  "How far feelings must fall, and then rise again, to count as a dip. The same size as the
  smallest gap the Overlay stripes as furthest apart."
  0.25)

(defn- dips
  "How many times the feelings `vs` fall by at least `swing` and then rise by at least as much."
  [vs]
  (loop [[v & more] (rest vs) hi (first vs) lo nil n 0]
    (cond
      (nil? v) n
      (nil? lo) (if (<= v (- hi swing)) (recur more hi v n) (recur more (max hi v) nil n))
      (>= v (+ lo swing)) (recur more v nil (inc n))
      :else (recur more hi (min lo v) n))))

(defn- swings
  "How many times the feelings `vs` move at least `swing` one way before turning: a dip and
  recovery is two, up-down-up-down is four."
  [vs]
  (loop [[v & more] (rest vs) dir nil ext (first vs) n 0]
    (cond
      (nil? v) n
      (and (not= dir :up) (>= v (+ ext swing)) (or dir (>= v (+ (first vs) swing)))) (recur more :up v (inc n))
      (and (not= dir :down) (<= v (- ext swing))) (recur more :down v (inc n))
      (= dir :up) (recur more dir (max ext v) n)
      (= dir :down) (recur more dir (min ext v) n)
      :else (recur more dir ext n))))

(defn shape
  "Shape measures from a person's pins (at least two): {:low {:u :v} :high {:u :v} :start
  :end :trend :recovery :dips :swings}. The curve never overshoots a pin, so the pins hold its
  highest and lowest points. :trend is end minus start; :recovery is end minus the lowest
  point; ties go to the earlier moment. Nil with fewer than two pins."
  [pins]
  (let [ps (sort-by :u (map #(select-keys % [:u :v]) pins))
        vs (mapv :v ps)
        earliest (fn [better] (reduce #(if (better (:v %2) (:v %1)) %2 %1) ps))]
    (when (>= (count ps) 2)
      (let [low (earliest <) high (earliest >)]
        {:low low :high high
         :start (first vs) :end (peek vs)
         :trend (- (peek vs) (first vs))
         :recovery (- (peek vs) (:v low))
         :dips (dips vs)
         :swings (swings vs)}))))

(defn timing
  "Early, midway or late, for a moment u between someone's start (0) and now (1)."
  [u]
  (cond (< u (/ 1 3)) "early" (< u (/ 2 3)) "midway" :else "late"))

(defn label
  "A short description of a shape, like \"Dipped early, then recovered\"."
  [{:keys [low high start trend recovery swings]}]
  (cond
    (>= swings 4) "Up and down"
    (and (< (:v low) -0.2) (>= (- start (:v low)) 0.3) (< (:u low) 0.85) (>= recovery 0.3)) (str "Dipped " (timing (:u low)) ", then recovered")
    (and (>= (:u low) 0.85) (<= trend -0.3)) "Fell, ending at their lowest"
    (and (>= (:u high) 0.85) (>= trend 0.3)) "Rose, ending at their highest"
    (>= trend 0.3) "Ended better than they started"
    (<= trend -0.3) "Ended worse than they started"
    :else "Stayed fairly level"))

;; ---------- Groups ----------

(def samples
  "How many points along each curve are compared when grouping."
  24)

(defn profile
  "The curve's feeling at `n` evenly spaced moments from start to now. Before the first pin
  and after the last, the curve holds its first and last feeling."
  ([curve] (profile curve samples))
  ([{:keys [f]} n] (mapv #(f (/ (+ % 0.5) n)) (range n))))

(def shift
  "How many samples one curve's moments may slide against another's when comparing them: 3
  of 24, an eighth of the way from start to now. So two people who dip at slightly different
  times still look alike."
  3)

(defn distance
  "How unlike two profiles are, on the -1..1 scale: the typical gap between them once each
  moment may slide up to `shift` samples to line up with the other's (dynamic time warping)."
  [a b]
  (let [n (count a)
        inf js/Infinity
        row0 (assoc (vec (repeat (inc n) inf)) 0 0)
        last-row (reduce (fn [prev x]
                           (reduce (fn [row y]
                                     (if (> (abs (- x y)) shift)
                                       (conj row inf)
                                       (let [d (- (a (dec x)) (b (dec y)))]
                                         (conj row (+ (* d d) (min (prev y) (peek row) (prev (dec y))))))))
                                   [inf] (range 1 (inc n))))
                         row0 (range 1 (inc n)))]
    (js/Math.sqrt (/ (peek last-row) n))))

(defn- merges
  "Average-linkage hierarchical clustering of `profiles`: every merge, closest first, as
  [height group-a group-b], where a group is a vector of indexes. Deterministic: ties merge the
  groups that come first."
  [profiles]
  (let [d (memoize (fn [i j] (distance (profiles i) (profiles j))))
        link (fn [a b] (/ (reduce + (for [i a j b] (d (min i j) (max i j)))) (* (count a) (count b))))]
    (loop [groups (mapv vector (range (count profiles))) out []]
      (if (< (count groups) 2)
        out
        (let [[h x y] (reduce (fn [best cand] (if (< (first cand) (first best)) cand best))
                              (for [x (range (count groups)) y (range (inc x) (count groups))]
                                [(link (groups x) (groups y)) x y]))
              joined (into (groups x) (groups y))]
          (recur (-> (into [] (keep-indexed #(when-not (#{x y} %1) %2)) groups) (conj joined))
                 (conj out [h (groups x) (groups y)])))))))

(def alike
  "When every curve is within this of the others (average linkage), there's one group."
  0.15)

(def max-groups 5)

(defn- cut
  "The groups left after merging until there are `k`."
  [n ms k]
  (reduce (fn [groups [_ a b]] (-> (into [] (remove #(or (= % a) (= % b))) groups) (conj (into a b))))
          (mapv vector (range n))
          (take (- n k) ms)))

(defn- silhouette
  "How well `groups` (vectors of indexes) separate, from -1 to 1: for each person, how much
  nearer they are to their own group than to the next nearest, averaged. A person alone in a
  group counts 0."
  [d groups]
  (let [mean-d (fn [i ix] (/ (reduce + (map #(d i %) ix)) (count ix)))]
    (/ (reduce + (for [g groups i g]
                   (if (= 1 (count g))
                     0
                     (let [a (mean-d i (remove #{i} g))
                           b (apply min (for [h groups :when (not= h g)] (mean-d i h)))]
                       (/ (- b a) (max a b 1e-9))))))
       (count (apply concat groups)))))

(defn- auto-k
  "How many groups to show: 1 when everyone is alike, otherwise the number, up to
  `max-groups`, whose groups separate best (fewer on a tie)."
  [profiles ms]
  (let [n (count profiles)
        d (memoize (fn [i j] (distance (profiles i) (profiles j))))]
    (if (< (first (peek ms)) alike)
      1
      (reduce (fn [best k] (if (> (silhouette d (cut n ms k)) (silhouette d (cut n ms best))) k best))
              (range 2 (inc (min max-groups (dec n))))))))

(defn group
  "Groups people whose curves look alike. `people` is a seq of {:id :curve}, in the order to
  keep; `k` is how many groups, or nil to choose. Each group is {:ids :mean :shape}: :mean is
  the average profile and :shape its measures. Largest group first. Fewer than 3 people with a
  curve: nil."
  [people k]
  (let [people (vec (filter :curve people))
        n (count people)]
    (when (>= n 3)
      (let [profiles (mapv (comp profile :curve) people)
            ms (merges profiles)
            k (if k (max 1 (min k (dec n))) (auto-k profiles ms))]
        (->> (cut n ms k)
             (map sort)
             (sort-by (juxt (comp - count) first))
             (mapv (fn [ix]
                     (let [mean (apply mapv (fn [& vs] (/ (reduce + vs) (count vs))) (map profiles ix))]
                       {:ids (mapv #(:id (people %)) ix)
                        :mean mean
                        :shape (shape (map-indexed (fn [i v] {:u (/ (+ i 0.5) samples) :v v}) mean))}))))))))
