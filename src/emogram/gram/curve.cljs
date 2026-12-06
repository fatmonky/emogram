(ns emogram.gram.curve
  (:require [emogram.gram.geometry :as geo]))

(defn- tangents
  "Fritsch–Carlson tangents for points xs, ys (sorted by x)."
  [xs ys]
  (let [n (count xs)
        dx (mapv - (rest xs) xs)
        m (mapv (fn [i] (/ (- (ys (inc i)) (ys i)) (dx i))) (range (dec n)))
        t (-> (vec (for [i (range n)]
                     (cond
                       (zero? i) (m 0)
                       (= i (dec n)) (m (- n 2))
                       (<= (* (m (dec i)) (m i)) 0) 0
                       :else (/ (+ (m (dec i)) (m i)) 2))))
              transient)]
    (loop [i 0 t t]
      (if (= i (dec n))
        {:dx dx :t (persistent! t)}
        (let [mi (m i)]
          (if (zero? mi)
            (recur (inc i) (-> t (assoc! i 0) (assoc! (inc i) 0)))
            (let [a (/ (t i) mi)
                  b (/ (t (inc i)) mi)
                  s (+ (* a a) (* b b))]
              (if (> s 9)
                (let [k (/ 3 (js/Math.sqrt s))]
                  (recur (inc i) (-> t (assoc! i (* k a mi)) (assoc! (inc i) (* k b mi)))))
                (recur (inc i) t)))))))))

(defn make-curve
  "Monotone cubic (Fritsch–Carlson) through the pins, sorted by time. It never overshoots a
  pin, so the curve always stays between the unhappy and smiley faces. Returns nil for
  fewer than two pins, otherwise {:u0 :u1 :f}, where (f u) is the feeling at time u."
  [pins]
  (let [sorted (sort-by :u (map #(select-keys % [:u :v]) pins))
        ;; two pins at the same moment: nudge the later one along
        pts (reduce (fn [acc p]
                      (let [prev (peek acc)]
                        (conj acc (if (and prev (<= (:u p) (:u prev)))
                                    (assoc p :u (+ (:u prev) 1e-4))
                                    p))))
                    [] sorted)
        n (count pts)]
    (when (>= n 2)
      (let [xs (mapv :u pts)
            ys (mapv :v pts)
            {:keys [dx t]} (tangents xs ys)
            f (fn [u-in]
                (let [u (geo/clamp u-in (xs 0) (xs (dec n)))
                      i (loop [i 0] (if (and (< i (- n 2)) (> u (xs (inc i)))) (recur (inc i)) i))
                      h (dx i)
                      s (/ (- u (xs i)) h)
                      s2 (* s s)
                      s3 (* s2 s)]
                  (+ (* (+ (* 2 s3) (* -3 s2) 1) (ys i))
                     (* (+ s3 (* -2 s2) s) h (t i))
                     (* (+ (* -2 s3) (* 3 s2)) (ys (inc i)))
                     (* (- s3 s2) h (t (inc i))))))]
        {:u0 (xs 0) :u1 (xs (dec n)) :f f}))))

(defn shade-path
  "SVG path data for a peak or trough shade: up from the `base` feeling to the span's edge
  ([[u v] ...]), along it and back down."
  [span base g]
  (let [[u-first] (first span) [u-last] (peek span)]
    (str "M" (.toFixed (geo/x g u-first) 1) " " (.toFixed (geo/y g base) 1)
         (apply str (for [[u v] span] (str "L" (.toFixed (geo/x g u) 1) " " (.toFixed (geo/y g v) 1))))
         "L" (.toFixed (geo/x g u-last) 1) " " (.toFixed (geo/y g base) 1) "Z")))

(defn curve-path
  "SVG path data for a curve drawn in the given geometry."
  ([c g] (curve-path c g 180))
  ([{:keys [u0 u1 f]} g samples]
   (apply str
          (for [k (range (inc samples))]
            (let [u (+ u0 (/ (* (- u1 u0) k) samples))]
              (str (if (zero? k) "M" "L")
                   (.toFixed (geo/x g u) 1) " " (.toFixed (geo/y g (f u)) 1)))))))
