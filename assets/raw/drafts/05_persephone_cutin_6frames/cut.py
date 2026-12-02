import cv2, numpy as np, sys
def cutout(path):
    img = cv2.imread(path)[0:490, 0:560].copy(); h, w = img.shape[:2]
    mask = np.full((h, w), cv2.GC_PR_BGD, np.uint8)
    cv2.ellipse(mask, (320, 260), (150, 210), 0, 0, 360, cv2.GC_PR_FGD, -1)
    mask[:, :12] = 0; mask[:, w-8:] = 0; mask[:3] = 0; mask[468:] = 0
    mask[12:102, 10:250] = 0; mask[88:140, 5:42] = 0
    mask[60:128, 190:246] = 0; mask[84:205, 414:430] = 0; mask[84:122, 430:500] = 0; mask[88:200, 494:540] = 0
    mask[0:80, 430:540] = 0                                  # floating ribbon top-right
    cv2.ellipse(mask, (322, 44), (44, 14), 0, 0, 360, 0, -1) # dark sky inside the halo ring (kept above the hair)
    yy, xx = np.mgrid[0:h, 0:w]
    ring = (xx >= 430) & (xx <= 500) & (yy >= 118) & (yy <= 172) & (np.hypot(xx - 465, yy - 158) > 21)
    mask[ring] = 0                                           # corners around the pomegranate
    for r in [(285,110,355,185),(250,190,380,300),(300,300,380,440),(448,140,482,175),(255,75,300,130),(330,90,395,140),(398,178,452,198)]:
        mask[r[1]:r[3], r[0]:r[2]] = cv2.GC_FGD
    bgd = np.zeros((1,65)); fgd = np.zeros((1,65))
    cv2.grabCut(img, mask, None, bgd, fgd, 12, cv2.GC_INIT_WITH_MASK)
    m = np.where((mask==1)|(mask==3),255,0).astype(np.uint8)
    n,lab,st,_ = cv2.connectedComponentsWithStats(m)
    keep = np.zeros_like(m); big = 1+np.argmax(st[1:,4])
    for i in range(1,n):
        if i==big or st[i,4] > 400: keep[lab==i]=255
    keep = cv2.erode(keep, np.ones((2,2),np.uint8))
    return img, keep
if __name__ == "__main__":
    img, keep = cutout('ps/concept.png')
    bg = np.zeros_like(img); bg[:] = (120,200,40); a = keep[...,None]/255.0
    cv2.imwrite('ps/cut_prev.png', (img*a+bg*(1-a)).astype(np.uint8))
